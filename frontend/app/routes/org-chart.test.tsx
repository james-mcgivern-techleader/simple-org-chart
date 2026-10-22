import { fireEvent, screen, waitFor, within } from "@testing-library/react";
import { MemoryRouter } from "react-router";
import { afterEach, beforeAll, describe, expect, it, vi } from "vitest";

import { AuthBoundary } from "../auth/auth-boundary";
import { SessionProvider } from "../auth/session-context";
import { renderWithTheme } from "../test/render";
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

const orgChart = [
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
  beforeAll(() => {
    Object.defineProperties(SVGSVGElement.prototype, {
      width: { configurable: true, value: { baseVal: { value: 1000 } } },
      height: { configurable: true, value: { baseVal: { value: 600 } } },
    });
  });

  afterEach(() => {
    vi.restoreAllMocks();
    vi.unstubAllGlobals();
  });

  it("renders every reporting tree from one full-tree request for a non-admin user", async () => {
    const fetchMock = renderOrgChart(jsonResponse(orgChart));

    expect(await screen.findByRole("heading", { level: 1, name: "Org Chart" })).toBeInTheDocument();
    expect(await screen.findByText("Grace Hopper")).toBeInTheDocument();
    expect(screen.getByText("Margaret Hamilton")).toBeInTheDocument();
    expect(screen.getByText("Katherine Johnson")).toBeInTheDocument();
    expect(screen.getByText("Dorothy Vaughan")).toBeInTheDocument();
    expect(screen.getByText("Engineering Lead")).toBeInTheDocument();
    expect(screen.getByText("katherine@example.com")).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Back to home" })).toHaveAttribute("href", "/");

    const graceHierarchy = screen.getByRole("list", { name: "Grace Hopper reporting hierarchy" });
    const [graceItem, margaretItem, katherineItem] = within(graceHierarchy).getAllByRole("listitem");
    expect(graceItem.querySelector(":scope > span")).toHaveTextContent("Grace Hopper, Director, grace@example.com");
    expect(margaretItem.querySelector(":scope > span")).toHaveTextContent(
      "Margaret Hamilton, Engineering Lead, margaret@example.com",
    );
    expect(katherineItem.querySelector(":scope > span")).toHaveTextContent(
      "Katherine Johnson, katherine@example.com",
    );
    expect(graceItem).toContainElement(margaretItem);
    expect(margaretItem).toContainElement(katherineItem);
    expect(screen.getByRole("list", { name: "Dorothy Vaughan reporting hierarchy" })).toBeInTheDocument();

    const chartRequests = fetchMock.mock.calls.filter(([input]) => requestPath(input) === "/api/org-chart");
    expect(chartRequests).toHaveLength(1);
    expect(fetchMock.mock.calls.some(([input]) => requestPath(input) === "/api/users/tree")).toBe(false);
    expect(fetchMock.mock.calls.some(([input]) => requestPath(input) === "/api/teams")).toBe(false);
  });

  it("uses the associated team colour for cards and white when no team is associated", async () => {
    renderOrgChart(jsonResponse(orgChart));

    const assignedCard = (await screen.findByText("Grace Hopper")).parentElement;
    const unassignedCard = screen.getByText("Dorothy Vaughan").parentElement;

    expect(assignedCard).toHaveStyle({ backgroundColor: "#123456" });
    expect(unassignedCard).toHaveStyle({ backgroundColor: "#ffffff" });
  });

  it("uses a readable foreground colour on a dark team-coloured card", async () => {
    renderOrgChart(jsonResponse([orgChart[0]]));

    const name = await screen.findByText("Grace Hopper");
    const card = name.parentElement;

    expect(card).toHaveStyle({ color: "#ffffff" });
    expect(screen.getByText("Director")).toHaveStyle({ color: "#ffffff" });
    expect(screen.getByText("grace@example.com")).toHaveStyle({ color: "#ffffff" });
    expect(screen.getByRole("button", { name: "Grace Hopper: hide reports" })).toHaveStyle({ color: "#ffffff" });
  });

  it("keeps a compact visible vertical gap between reporting levels", async () => {
    renderOrgChart(jsonResponse([orgChart[0]]));

    const managerCard = await screen.findByText("Grace Hopper");
    const reportCard = screen.getByText("Margaret Hamilton");
    const managerNode = managerCard.closest("g.rd3t-node");
    const reportNode = reportCard.closest("g.rd3t-node");

    expect(managerNode).not.toBeNull();
    expect(reportNode).not.toBeNull();

    const verticalPosition = (node: Element | null): number => {
      const transform = node?.getAttribute("transform") ?? "";
      const match = /^translate\([-\d.]+,\s*([-\d.]+)\)/.exec(transform);
      expect(match).not.toBeNull();
      return Number(match?.[1]);
    };

    const cardHeight = 104;
    const minimumVisibleGap = 40;
    const maximumVisibleGap = 80;
    const reportingLevelGap = verticalPosition(reportNode) - verticalPosition(managerNode);
    expect(reportingLevelGap).toBeGreaterThanOrEqual(cardHeight + minimumVisibleGap);
    expect(reportingLevelGap).toBeLessThanOrEqual(cardHeight + maximumVisibleGap);
  });

  it("centres the reporting tree within its viewport", async () => {
    vi.spyOn(HTMLElement.prototype, "clientWidth", "get").mockReturnValue(800);
    renderOrgChart(jsonResponse([orgChart[0]]));

    await screen.findByText("Grace Hopper");
    const chart = screen.getByRole("region", { name: "Grace Hopper reporting tree" });
    const treeGroup = chart.querySelector("g.rd3t-g");

    expect(treeGroup).not.toBeNull();
    await waitFor(() => {
      expect(treeGroup).toHaveAttribute("transform", "translate(400,90) scale(0.78)");
    });
  });

  it("collapses and expands a manager's reports with an identified accessible control", async () => {
    renderOrgChart(jsonResponse([orgChart[0]]));

    const hideReports = await screen.findByRole("button", { name: "Grace Hopper: hide reports" });
    expect(hideReports).toHaveAttribute("aria-expanded", "true");
    const chart = screen.getByRole("region", { name: "Grace Hopper reporting tree" });
    expect(within(chart).getByText("Margaret Hamilton")).toBeInTheDocument();

    fireEvent.click(hideReports);

    const showReports = screen.getByRole("button", { name: "Grace Hopper: show reports" });
    expect(showReports).toHaveAttribute("aria-expanded", "false");
    expect(within(chart).queryByText("Margaret Hamilton")).toBeNull();

    fireEvent.click(showReports);
    expect(screen.getByRole("button", { name: "Grace Hopper: hide reports" })).toHaveAttribute(
      "aria-expanded",
      "true",
    );
    expect(within(chart).getByText("Margaret Hamilton")).toBeInTheDocument();
  });

  it("shows progress while the full tree is loading", async () => {
    renderOrgChart(new Promise(() => undefined));

    await screen.findByRole("heading", { level: 1, name: "Org Chart" });
    expect(screen.getByRole("progressbar", { name: "Loading org chart" })).toBeInTheDocument();
  });

  it("shows an empty state when no users exist", async () => {
    renderOrgChart(jsonResponse([]));

    expect(await screen.findByText("No users found.")).toBeInTheDocument();
  });

  it.each([
    ["an unsuccessful response", jsonResponse({}, 500)],
    ["a malformed tree", jsonResponse([{ id: "broken" }])],
    ["a malformed nested team", jsonResponse([{
      ...orgChart[0],
      reports: [{ ...orgChart[0].reports[0], team: { id: "team", name: "Team" } }],
    }])],
    ["a malformed nested job role", jsonResponse([{
      ...orgChart[0],
      reports: [{ ...orgChart[0].reports[0], jobRole: { id: "role" } }],
    }])],
    ["an invalid nested team colour", jsonResponse([{
      ...orgChart[0],
      reports: [{
        ...orgChart[0].reports[0],
        team: { id: "team", name: "Team", colour: "blue" },
      }],
    }])],
  ])("shows an error for %s", async (_label, response) => {
    renderOrgChart(response);

    expect(await screen.findByRole("alert")).toHaveTextContent(
      "We couldn’t load the org chart. Please try again.",
    );
  });
});
