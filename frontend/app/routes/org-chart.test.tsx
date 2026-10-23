import { fireEvent, screen, within } from "@testing-library/react";
import { MemoryRouter } from "react-router";
import { afterEach, describe, expect, it, vi } from "vitest";

import { AuthBoundary } from "../auth/auth-boundary";
import { SessionProvider } from "../auth/session-context";
import { renderWithTheme } from "../test/render";
import type { UserTreeNode } from "./org-chart-model";

const graphBoundary = vi.hoisted(() => ({
  roots: [] as UserTreeNode[][],
}));

vi.mock("./org-chart-graph", () => ({
  OrgChartGraph: ({
    roots,
    onRenderError,
  }: {
    roots: UserTreeNode[];
    onRenderError: () => void;
  }) => {
    graphBoundary.roots.push(roots);
    return (
      <section aria-label="Organisation reporting forest" role="region">
        <button onClick={onRenderError} type="button">Simulate graph error</button>
      </section>
    );
  },
}));

import OrgChartRoute from "./org-chart";

const authenticatedSession = {
  authenticated: true,
  user: {
    id: "user-1",
    fullName: "Ada Lovelace",
    email: "ada@example.com",
    roles: ["USER"],
  },
};

const orgChart: UserTreeNode[] = [
  {
    id: "root-1",
    fullName: "Grace Hopper",
    email: "grace@example.com",
    managerId: null,
    team: { id: "team-platform", name: "Platform", colour: "#123456" },
    jobRole: { id: "role-director", name: "Director" },
    roles: ["USER"],
    reports: [
      {
        id: "child-1",
        fullName: "Margaret Hamilton",
        email: "margaret@example.com",
        managerId: "root-1",
        team: null,
        jobRole: { id: "role-lead", name: "Engineering Lead" },
        roles: ["USER"],
        reports: [
          {
            id: "grandchild-1",
            fullName: "Katherine Johnson",
            email: "katherine@example.com",
            managerId: "child-1",
            team: null,
            jobRole: null,
            roles: ["USER"],
            reports: [],
          },
        ],
      },
    ],
  },
  {
    id: "root-2",
    fullName: "Dorothy Vaughan",
    email: "dorothy@example.com",
    managerId: null,
    team: null,
    jobRole: { id: "role-manager", name: "Manager" },
    roles: ["USER", "ADMIN"],
    reports: [],
  },
];

function jsonResponse(payload: unknown, status = 200): Response {
  return new Response(JSON.stringify(payload), {
    status,
    headers: { "Content-Type": "application/json" },
  });
}

function requestPath(input: RequestInfo | URL): string {
  if (input instanceof Request) {
    return new URL(input.url).pathname;
  }
  return new URL(input.toString(), window.location.href).pathname;
}

function renderOrgChart(
  chartResponse: Response | Promise<Response>,
): ReturnType<typeof vi.fn> {
  const fetchMock = vi.fn((input: RequestInfo | URL) => {
    const path = requestPath(input);
    if (path === "/api/session") {
      return Promise.resolve(jsonResponse(authenticatedSession));
    }
    if (path === "/api/csrf") {
      return Promise.resolve(jsonResponse({
        parameterName: "_csrf",
        headerName: "X-XSRF-TOKEN",
        token: "csrf-value",
      }));
    }
    return Promise.resolve(chartResponse);
  });
  vi.stubGlobal("fetch", fetchMock);

  renderWithTheme(
    <SessionProvider>
      <AuthBoundary>
        <MemoryRouter>
          <OrgChartRoute />
        </MemoryRouter>
      </AuthBoundary>
    </SessionProvider>,
  );
  return fetchMock;
}

describe("OrgChartRoute", () => {
  afterEach(() => {
    graphBoundary.roots.length = 0;
    vi.restoreAllMocks();
    vi.unstubAllGlobals();
  });

  it("renders every root in one graph from one full-forest request", async () => {
    const fetchMock = renderOrgChart(jsonResponse(orgChart));

    expect(await screen.findByRole("heading", { level: 1, name: "Org Chart" })).toBeInTheDocument();
    expect(await screen.findByRole("region", { name: "Organisation reporting forest" })).toBeInTheDocument();
    expect(screen.getAllByRole("region", { name: "Organisation reporting forest" })).toHaveLength(1);
    expect(graphBoundary.roots).toHaveLength(1);
    expect(graphBoundary.roots[0]?.map((root) => root.id)).toEqual(["root-1", "root-2"]);
    expect(screen.getByRole("link", { name: "Back to home" })).toHaveAttribute("href", "/");

    const chartRequests = fetchMock.mock.calls.filter(([input]) => requestPath(input) === "/api/org-chart");
    expect(chartRequests).toHaveLength(1);
    expect(fetchMock.mock.calls.some(([input]) => requestPath(input) === "/api/users/tree")).toBe(false);
    expect(fetchMock.mock.calls.some(([input]) => requestPath(input) === "/api/teams")).toBe(false);
  });

  it("renders one complete accessible hierarchy containing every root and descendant", async () => {
    renderOrgChart(jsonResponse(orgChart));

    const hierarchy = await screen.findByRole("list", { name: "Organisation reporting hierarchy" });
    expect(screen.getAllByRole("list", { name: "Organisation reporting hierarchy" })).toHaveLength(1);
    const [grace, margaret, katherine, dorothy] = within(hierarchy).getAllByRole("listitem");
    expect(grace.querySelector(":scope > span")).toHaveTextContent(
      "Grace Hopper, Director, grace@example.com",
    );
    expect(margaret.querySelector(":scope > span")).toHaveTextContent(
      "Margaret Hamilton, Engineering Lead, margaret@example.com",
    );
    expect(katherine.querySelector(":scope > span")).toHaveTextContent(
      "Katherine Johnson, katherine@example.com",
    );
    expect(dorothy.querySelector(":scope > span")).toHaveTextContent(
      "Dorothy Vaughan, Manager, dorothy@example.com",
    );
    expect(grace).toContainElement(margaret);
    expect(margaret).toContainElement(katherine);
    expect(grace).not.toContainElement(dorothy);
  });

  it("keeps the complete accessible hierarchy when graph rendering fails", async () => {
    renderOrgChart(jsonResponse(orgChart));
    const hierarchy = await screen.findByRole("list", { name: "Organisation reporting hierarchy" });

    fireEvent.click(screen.getByRole("button", { name: "Simulate graph error" }));

    expect(await screen.findByRole("alert")).toHaveTextContent(
      "We couldn’t render the visual org chart.",
    );
    expect(hierarchy).toBeInTheDocument();
    expect(within(hierarchy).getAllByRole("listitem")).toHaveLength(4);
  });

  it("shows progress while the full forest is loading", async () => {
    renderOrgChart(new Promise(() => undefined));

    expect(await screen.findByRole("progressbar", { name: "Loading org chart" })).toBeInTheDocument();
  });

  it("shows an empty state when no users exist", async () => {
    renderOrgChart(jsonResponse([]));

    expect(await screen.findByText("No users found.")).toBeInTheDocument();
    expect(screen.queryByRole("region", { name: "Organisation reporting forest" })).toBeNull();
  });

  it.each([
    ["an unsuccessful response", jsonResponse({}, 500)],
    ["a malformed tree", jsonResponse([{ id: "broken" }])],
    ["a malformed nested team", jsonResponse([{
      ...orgChart[0],
      reports: [{ ...orgChart[0]!.reports[0], team: { id: "team", name: "Team" } }],
    }])],
    ["a malformed nested job role", jsonResponse([{
      ...orgChart[0],
      reports: [{ ...orgChart[0]!.reports[0], jobRole: { id: "role" } }],
    }])],
    ["an invalid nested team colour", jsonResponse([{
      ...orgChart[0],
      reports: [{
        ...orgChart[0]!.reports[0],
        team: { id: "team", name: "Team", colour: "blue" },
      }],
    }])],
  ])("shows an error for %s", async (_label, response) => {
    renderOrgChart(response);

    expect(await screen.findByRole("alert")).toHaveTextContent(
      "We couldn’t load the org chart. Please try again.",
    );
  });

  it("passes validated team colours, roles, and emails to the graph model", async () => {
    renderOrgChart(jsonResponse(orgChart));
    await screen.findByRole("region", { name: "Organisation reporting forest" });

    expect(graphBoundary.roots[0]).toEqual(orgChart);
    expect(graphBoundary.roots[0]?.[0]).toMatchObject({
      email: "grace@example.com",
      team: { colour: "#123456" },
      jobRole: { name: "Director" },
      roles: ["USER"],
    });
  });
});
