import { fireEvent, screen, within } from "@testing-library/react";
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

const userTree = [
  {
    id: "root-1",
    fullName: "Grace Hopper",
    email: "grace@example.com",
    managerId: null,
    teamId: "team-platform",
    jobRole: "Director",
    roles: ["USER"],
    reports: [
      {
        id: "child-1",
        fullName: "Margaret Hamilton",
        email: "margaret@example.com",
        managerId: "root-1",
        teamId: null,
        jobRole: "Engineering Lead",
        roles: ["USER"],
        reports: [
          {
            id: "grandchild-1",
            fullName: "Katherine Johnson",
            email: "katherine@example.com",
            managerId: "child-1",
            teamId: null,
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
    teamId: null,
    jobRole: "Manager",
    roles: ["USER", "ADMIN"],
    reports: [],
  },
];

const teams = [
  { id: "team-platform", name: "Platform", colour: "#123456" },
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
  treeResponse: Response | Promise<Response>,
  teamsResponse: Response | Promise<Response> = jsonResponse(teams),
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
    if (path === "/api/teams") {
      return Promise.resolve(teamsResponse);
    }
    return Promise.resolve(treeResponse);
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
    const fetchMock = renderOrgChart(jsonResponse(userTree));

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

    const treeRequests = fetchMock.mock.calls.filter(([input]) => requestPath(input) === "/api/users/tree");
    expect(treeRequests).toHaveLength(1);
  });

  it("uses the associated team colour for cards and white when no team is associated", async () => {
    renderOrgChart(jsonResponse(userTree));

    const assignedCard = (await screen.findByText("Grace Hopper")).parentElement;
    const unassignedCard = screen.getByText("Dorothy Vaughan").parentElement;

    expect(assignedCard).toHaveStyle({ backgroundColor: "#123456" });
    expect(unassignedCard).toHaveStyle({ backgroundColor: "#ffffff" });
  });

  it("uses a readable foreground colour on a dark team-coloured card", async () => {
    renderOrgChart(jsonResponse([userTree[0]]));

    const name = await screen.findByText("Grace Hopper");
    const card = name.parentElement;

    expect(card).toHaveStyle({ color: "#ffffff" });
    expect(screen.getByText("Director")).toHaveStyle({ color: "#ffffff" });
    expect(screen.getByText("grace@example.com")).toHaveStyle({ color: "#ffffff" });
    expect(screen.getByRole("button", { name: "Grace Hopper: hide reports" })).toHaveStyle({ color: "#ffffff" });
  });

  it("leaves a visible horizontal gap between reporting levels", async () => {
    renderOrgChart(jsonResponse([userTree[0]]));

    const managerCard = await screen.findByText("Grace Hopper");
    const reportCard = screen.getByText("Margaret Hamilton");
    const managerNode = managerCard.closest("g.rd3t-node");
    const reportNode = reportCard.closest("g.rd3t-node");

    expect(managerNode).not.toBeNull();
    expect(reportNode).not.toBeNull();

    const horizontalPosition = (node: Element | null): number => {
      const transform = node?.getAttribute("transform") ?? "";
      const match = /^translate\(([-\d.]+),/.exec(transform);
      expect(match).not.toBeNull();
      return Number(match?.[1]);
    };

    const cardWidth = 240;
    const minimumVisibleGap = 40;
    expect(horizontalPosition(reportNode) - horizontalPosition(managerNode)).toBeGreaterThanOrEqual(
      cardWidth + minimumVisibleGap,
    );
  });

  it("collapses and expands a manager's reports with an identified accessible control", async () => {
    renderOrgChart(jsonResponse([userTree[0]]));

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
  ])("shows an error for %s", async (_label, response) => {
    renderOrgChart(response);

    expect(await screen.findByRole("alert")).toHaveTextContent(
      "We couldn’t load the org chart. Please try again.",
    );
  });
});
