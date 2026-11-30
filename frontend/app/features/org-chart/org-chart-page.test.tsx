import { act, fireEvent, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter, useLocation, useNavigate } from "react-router";
import { afterEach, describe, expect, it, vi } from "vitest";

import { AuthBoundary } from "../../auth/auth-boundary";
import { SessionProvider } from "../../auth/session-context";
import { renderWithTheme } from "../../test/render";
import type { LoadOrgChartResult } from "./api";
import type { PositionTreeNode } from "./model";

const graphBoundary = vi.hoisted(() => ({
  roots: [] as PositionTreeNode[][],
  focusedPositionIds: [] as (string | undefined)[],
  onEditPositions: [] as (((id: string) => void) | undefined)[],
  onViewProfiles: [] as (((id: string) => void) | undefined)[],
  focusedUserIds: [] as (string | undefined)[],
  initialExpansion: [] as ("progressive" | "all" | undefined)[],
  loadReports: [] as (
    ((managerPositionId: string, signal: AbortSignal) => Promise<LoadOrgChartResult>) | undefined
  )[],
  onEditUsers: [] as (((userId: string) => void) | undefined)[],
  onReportsLoaded: [] as (
    ((reports: PositionTreeNode[], managerPositionId: string) => void) | undefined
  )[],
}));

vi.mock("./graph", () => ({
  OrgChartGraph: ({
    roots,
    onRenderError,
    focusedUserId,
    focusedPositionId,
    onEditPosition,
    onViewProfile,
    initialExpansion,
    loadReports,
    onEditUser,
    onReportsLoaded,
  }: {
    roots: PositionTreeNode[];
    onRenderError: () => void;
    focusedUserId?: string;
    focusedPositionId?: string;
    onEditPosition?: (id: string) => void;
    onViewProfile?: (id: string) => void;
    initialExpansion?: "progressive" | "all";
    loadReports?: (managerPositionId: string, signal: AbortSignal) => Promise<LoadOrgChartResult>;
    onEditUser?: (userId: string) => void;
    onReportsLoaded?: (reports: PositionTreeNode[], managerPositionId: string) => void;
  }) => {
    graphBoundary.roots.push(roots);
    graphBoundary.focusedPositionIds.push(focusedPositionId);
    graphBoundary.onEditPositions.push(onEditPosition);
    graphBoundary.onViewProfiles.push(onViewProfile);
    graphBoundary.focusedUserIds.push(focusedUserId);
    graphBoundary.initialExpansion.push(initialExpansion);
    graphBoundary.loadReports.push(loadReports);
    graphBoundary.onEditUsers.push(onEditUser);
    graphBoundary.onReportsLoaded.push(onReportsLoaded);
    return (
      <section aria-label="Organisation reporting forest" role="region">
        <button onClick={onRenderError} type="button">
          Simulate graph error
        </button>
      </section>
    );
  },
}));

import { OrgChartPage } from "./org-chart-page";

const authenticatedSession = {
  authenticated: true,
  profileComplete: true,
  user: {
    id: "0199aabb-5678-7abc-8def-012345678019",
    fullName: "Ada Lovelace",
    email: "ada@example.com",
    roles: ["USER"],
  },
};

const orgChart: PositionTreeNode[] = [
  {
    id: "00000000-0000-7000-8000-000000000014",
    occupancy: "OCCUPIED",
    occupant: {
      id: "00000000-0000-7000-8000-000000000014",
      fullName: "Grace Hopper",
      email: "grace@example.com",
      supplierName: "External Partners Ltd",
    },
    managerPositionId: null,
    team: { id: "0199aabb-5678-7abc-8def-012345678017", name: "Platform", colour: "#123456" },
    jobRole: { id: "00000000-0000-7000-8000-000000000011", name: "Director" },
    reportCount: 1,
    reports: [
      {
        id: "00000000-0000-7000-8000-000000000004",
        occupancy: "OCCUPIED",
        occupant: {
          id: "00000000-0000-7000-8000-000000000004",
          fullName: "Margaret Hamilton",
          email: "margaret@example.com",
          supplierName: null,
        },
        managerPositionId: "00000000-0000-7000-8000-000000000014",
        team: null,
        jobRole: { id: "00000000-0000-7000-8000-000000000012", name: "Engineering Lead" },
        reportCount: 1,
        reports: [
          {
            id: "00000000-0000-7000-8000-000000000006",
            occupancy: "OCCUPIED",
            occupant: {
              id: "00000000-0000-7000-8000-000000000006",
              fullName: "Katherine Johnson",
              email: "katherine@example.com",
              supplierName: null,
            },
            managerPositionId: "00000000-0000-7000-8000-000000000004",
            team: null,
            jobRole: { id: "20000000-0000-7000-8000-000000000001", name: "Engineer" },
            reportCount: 0,
            reports: [],
          },
        ],
      },
    ],
  },
  {
    id: "00000000-0000-7000-8000-000000000015",
    occupancy: "OCCUPIED",
    occupant: {
      id: "00000000-0000-7000-8000-000000000015",
      fullName: "Dorothy Vaughan",
      email: "dorothy@example.com",
      supplierName: null,
    },
    managerPositionId: null,
    team: null,
    jobRole: { id: "00000000-0000-7000-8000-000000000013", name: "Manager" },
    reportCount: 0,
    reports: [],
  },
];

function browserPayload(value: unknown): unknown {
  if (Array.isArray(value)) return value.map(browserPayload);
  if (value === null || typeof value !== "object") return value;
  return Object.fromEntries(
    Object.entries(value).flatMap(([key, item]) =>
      key === "supplierName" && item === null ? [] : [[key, browserPayload(item)]],
    ),
  );
}

function jsonResponse(payload: unknown, status = 200): Response {
  return new Response(JSON.stringify(browserPayload(payload)), {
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

function LocationObserver() {
  const location = useLocation();
  const navigate = useNavigate();
  return (
    <>
      <output aria-label="Current URL">
        {location.pathname}
        {location.search}
      </output>
      <button onClick={() => navigate(-1)}>Back</button>
      <button onClick={() => navigate(1)}>Forward</button>
    </>
  );
}

function renderOrgChart(
  chartResponse: Response | Promise<Response> | ((path: string) => Response | Promise<Response>),
  initialEntry = "/org-chart",
  session = authenticatedSession,
): ReturnType<typeof vi.fn> {
  const fetchMock = vi.fn((input: RequestInfo | URL) => {
    const path = requestPath(input);
    if (path === "/api/session") {
      return Promise.resolve(jsonResponse(session));
    }
    if (path === "/api/csrf") {
      return Promise.resolve(
        jsonResponse({
          parameterName: "_csrf",
          headerName: "X-XSRF-TOKEN",
          token: "csrf-value",
        }),
      );
    }
    return Promise.resolve(
      typeof chartResponse === "function" ? chartResponse(path) : chartResponse,
    );
  });
  vi.stubGlobal("fetch", fetchMock);

  renderWithTheme(
    <SessionProvider>
      <AuthBoundary>
        <MemoryRouter initialEntries={[initialEntry]}>
          <OrgChartPage />
          <LocationObserver />
        </MemoryRouter>
      </AuthBoundary>
    </SessionProvider>,
  );
  return fetchMock;
}

describe("OrgChartPage", () => {
  afterEach(() => {
    graphBoundary.roots.length = 0;
    graphBoundary.focusedUserIds.length = 0;
    graphBoundary.focusedPositionIds.length = 0;
    graphBoundary.onEditPositions.length = 0;
    graphBoundary.onViewProfiles.length = 0;
    graphBoundary.initialExpansion.length = 0;
    graphBoundary.loadReports.length = 0;
    graphBoundary.onEditUsers.length = 0;
    graphBoundary.onReportsLoaded.length = 0;
    vi.restoreAllMocks();
    vi.unstubAllGlobals();
  });

  it("refreshes an unteamed vacancy report count after each accepted load, including no reports", async () => {
    const root: PositionTreeNode = {
      ...orgChart[0],
      occupancy: "VACANT",
      occupant: null,
      team: null,
      reports: [],
      reportCount: 4,
    };
    renderOrgChart(jsonResponse([root]));
    const hierarchy = await screen.findByRole("list", { name: "Organisation reporting hierarchy" });
    expect(within(hierarchy).getByText("Vacant, Director, 4 reports")).toBeInTheDocument();
    const report: PositionTreeNode = {
      ...orgChart[0].reports[0],
      occupancy: "VACANT",
      occupant: null,
      reports: [],
      reportCount: 0,
    };
    act(() => graphBoundary.onReportsLoaded.at(-1)?.([report], root.id));
    expect(within(hierarchy).getByText("Vacant, Director, 1 report")).toBeInTheDocument();
    expect(within(hierarchy).getByText("Vacant, Engineering Lead, 0 reports")).toBeInTheDocument();
    act(() => graphBoundary.onReportsLoaded.at(-1)?.([], root.id));
    expect(within(hierarchy).getByText("Vacant, Director, 0 reports")).toBeInTheDocument();
    expect(within(hierarchy).getAllByRole("listitem")).toHaveLength(1);
    expect(hierarchy).not.toHaveTextContent(/grace@|supplier|contractor/i);
  });

  it("includes progressively loaded vacancies in the accessible hierarchy", async () => {
    const root: PositionTreeNode = { ...orgChart[0], reports: [] };
    renderOrgChart(jsonResponse([root]));
    await screen.findByRole("region", { name: "Organisation reporting forest" });
    const vacancy: PositionTreeNode = {
      ...orgChart[0].reports[0],
      occupancy: "VACANT",
      occupant: null,
      team: null,
      reports: [],
    };
    act(() => graphBoundary.onReportsLoaded.at(-1)?.([vacancy], root.id));
    const hierarchy = screen.getByRole("list", { name: "Organisation reporting hierarchy" });
    expect(within(hierarchy).getByText("Vacant, Engineering Lead, 1 report")).toBeInTheDocument();
    expect(within(hierarchy).getAllByRole("listitem")).toHaveLength(2);
  });

  it("exposes vacancy role accessibly and lets admins edit the focused position", async () => {
    const vacant: PositionTreeNode = {
      ...orgChart[0],
      occupancy: "VACANT",
      occupant: null,
      reports: [],
      reportCount: 3,
    };
    const fetchMock = renderOrgChart(jsonResponse(vacant), `/org-chart?positionId=${vacant.id}`, {
      ...authenticatedSession,
      user: { ...authenticatedSession.user, roles: ["USER", "ADMIN"] },
    });
    const hierarchy = await screen.findByRole("list", { name: "Organisation reporting hierarchy" });
    const rootLabel = hierarchy.querySelector("li > span");
    expect(rootLabel).toHaveTextContent("Vacant, Director, Platform, 3 reports");
    expect(rootLabel).not.toHaveTextContent(/grace@|supplier|contractor/i);
    expect(chartPaths(fetchMock)).toEqual([`/api/org-chart/focused-position/${vacant.id}`]);
    expect(graphBoundary.focusedPositionIds.at(-1)).toBe(vacant.id);
    act(() => graphBoundary.onEditPositions.at(-1)?.(vacant.id));
    expect(screen.getByLabelText("Current URL")).toHaveTextContent(
      `/positions?editPositionId=${vacant.id}`,
    );
  });

  it.each(["positionId=p&userId=u", "positionId=p&teamId=t", "positionId=p&positionId=q"])(
    "rejects contradictory position focus %s before loading",
    async (query) => {
      const fetchMock = renderOrgChart(jsonResponse(orgChart), `/org-chart?${query}`);
      expect(await screen.findByRole("alert")).toHaveTextContent("Choose one");
      expect(chartPaths(fetchMock)).toEqual([]);
      expect(screen.getByRole("link", { name: "Reset search" })).toHaveAttribute(
        "href",
        "/org-chart",
      );
    },
  );

  it("renders every root in one graph from one full-forest request", async () => {
    const fetchMock = renderOrgChart(jsonResponse(orgChart));

    expect(await screen.findByRole("heading", { level: 1, name: "Org Chart" })).toBeInTheDocument();
    expect(
      await screen.findByRole("region", { name: "Organisation reporting forest" }),
    ).toBeInTheDocument();
    expect(screen.getAllByRole("region", { name: "Organisation reporting forest" })).toHaveLength(
      1,
    );
    expect(graphBoundary.roots).toHaveLength(1);
    expect(graphBoundary.roots[0]?.map((root) => root.id)).toEqual([
      "00000000-0000-7000-8000-000000000014",
      "00000000-0000-7000-8000-000000000015",
    ]);
    expect(screen.getByRole("link", { name: "Back to home" })).toHaveAttribute("href", "/");

    const chartRequests = fetchMock.mock.calls.filter(
      ([input]) => requestPath(input) === "/api/org-chart/default",
    );
    expect(chartRequests).toHaveLength(1);
    expect(fetchMock.mock.calls.some(([input]) => requestPath(input) === "/api/users/tree")).toBe(
      false,
    );
    expect(fetchMock.mock.calls.some(([input]) => requestPath(input) === "/api/teams")).toBe(false);
  });

  it("omits position editing for non-admin sessions", async () => {
    renderOrgChart(jsonResponse(orgChart));

    await screen.findByRole("region", { name: "Organisation reporting forest" });
    expect(graphBoundary.onEditPositions.at(-1)).toBeUndefined();
  });

  it("lets admins edit an occupied position without routing to its distinct person UUID", async () => {
    const occupantId = "40000000-0000-7000-8000-000000000001";
    const positionId = "10000000-0000-7000-8000-000000000001";
    const occupied: PositionTreeNode = {
      ...orgChart[0],
      id: positionId,
      reports: [],
      reportCount: 0,
      occupancy: "OCCUPIED",
      occupant: { ...orgChart[0].occupant!, id: occupantId },
    };
    renderOrgChart(jsonResponse([occupied]), "/org-chart", {
      ...authenticatedSession,
      user: { ...authenticatedSession.user, roles: ["USER", "ADMIN"] },
    });
    await screen.findByRole("region", { name: "Organisation reporting forest" });
    expect(graphBoundary.onEditUsers.at(-1)).toBeUndefined();
    act(() => graphBoundary.onEditPositions.at(-1)?.(positionId));
    expect(screen.getByLabelText("Current URL")).toHaveTextContent(
      `/positions?editPositionId=${positionId}`,
    );
    expect(screen.getByLabelText("Current URL")).not.toHaveTextContent(occupantId);
  });

  it("navigates the selected occupied chart node to its directory profile by person ID", async () => {
    const occupantId = "40000000-0000-7000-8000-000000000001";
    const positionId = "10000000-0000-7000-8000-000000000001";
    const occupied: PositionTreeNode = {
      ...orgChart[0],
      id: positionId,
      reports: [],
      reportCount: 0,
      occupancy: "OCCUPIED",
      occupant: { ...orgChart[0].occupant!, id: occupantId },
    };
    renderOrgChart(jsonResponse([occupied]));
    await screen.findByRole("region", { name: "Organisation reporting forest" });

    act(() => graphBoundary.onViewProfiles.at(-1)?.(occupantId));

    expect(screen.getByLabelText("Current URL")).toHaveTextContent(
      `/directory/people/${occupantId}`,
    );
    expect(screen.getByLabelText("Current URL")).not.toHaveTextContent(positionId);
  });

  it("wires the authenticated direct-report loader only for the default chart", async () => {
    const fetchMock = renderOrgChart((path) =>
      path === "/api/org-chart/default" ? jsonResponse(orgChart) : jsonResponse([]),
    );
    await screen.findByRole("region", { name: "Organisation reporting forest" });
    const loadReports = graphBoundary.loadReports.at(-1);
    const controller = new AbortController();

    expect(loadReports).toEqual(expect.any(Function));
    await expect(
      loadReports?.("00000000-0000-7000-8000-000000000008", controller.signal),
    ).resolves.toEqual({
      status: "success",
      roots: [],
    });
    expect(chartPaths(fetchMock)).toEqual([
      "/api/org-chart/default",
      "/api/org-chart/positions/00000000-0000-7000-8000-000000000008/reports",
    ]);
  });

  it("shows an alphabetical team colour key beneath the chart without duplicate teams", async () => {
    const chartWithRepeatedTeams: PositionTreeNode[] = [
      {
        ...orgChart[0],
        reports: [
          {
            ...orgChart[0].reports[0],
            team: {
              id: "0199aabb-5678-7abc-8def-012345678017",
              name: "Platform",
              colour: "#123456",
            },
          },
        ],
      },
      {
        ...orgChart[1],
        team: { id: "00000000-0000-7000-8000-000000000016", name: "Analytics", colour: "#abcdef" },
      },
    ];
    renderOrgChart(jsonResponse(chartWithRepeatedTeams));

    const chart = await screen.findByRole("region", { name: "Organisation reporting forest" });
    const key = screen.getByRole("region", { name: "Team colour key" });
    expect(chart.compareDocumentPosition(key) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
    expect(within(key).getAllByRole("listitem")).toHaveLength(2);
    expect(
      within(key)
        .getAllByRole("listitem")
        .map((item) => item.textContent),
    ).toEqual(["Analytics", "Platform"]);
    expect(within(key).getByRole("img", { name: "Analytics colour: #abcdef" })).toHaveStyle({
      backgroundColor: "#abcdef",
    });
    expect(within(key).getByRole("img", { name: "Platform colour: #123456" })).toHaveStyle({
      backgroundColor: "#123456",
    });
    const controls = screen.getByRole("region", { name: "Org chart controls" });
    expect(controls).toContainElement(key);
    expect(within(controls).getByRole("link", { name: "Show full org" })).toBeInTheDocument();
  });

  it("links to the server-rendered full org after the chart without forwarding search parameters", async () => {
    const fetchMock = renderOrgChart((path) => {
      if (path === "/api/org-chart/focused-user/00000000-0000-7000-8000-000000000004")
        return jsonResponse(orgChart[0]);
      return jsonResponse({}, 404);
    }, "/org-chart?view=compact&userId=00000000-0000-7000-8000-000000000004");
    const chart = await screen.findByRole("region", { name: "Organisation reporting forest" });
    const controls = screen.getByRole("region", { name: "Org chart controls" });
    const showFullOrg = within(controls).getByRole("link", { name: "Show full org" });

    expect(chart.compareDocumentPosition(controls) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
    expect(showFullOrg).toHaveAttribute("href", "/full-org-chart");
    expect(chartPaths(fetchMock)).toEqual([
      "/api/org-chart/focused-user/00000000-0000-7000-8000-000000000004",
    ]);
    expect(chartPaths(fetchMock)).not.toContain("/api/org-chart");
  });

  it("right-aligns the full-org link when there is no team key", async () => {
    renderOrgChart(jsonResponse([orgChart[1]]));

    await screen.findByRole("region", { name: "Organisation reporting forest" });
    const controls = screen.getByRole("region", { name: "Org chart controls" });
    const link = within(controls).getByRole("link", { name: "Show full org" });

    expect(screen.queryByRole("region", { name: "Team colour key" })).toBeNull();
    expect(link.parentElement).toHaveStyle({ marginLeft: "auto" });
  });

  it("updates the team colour key when expanded reports introduce a team", async () => {
    renderOrgChart(jsonResponse(orgChart));
    const key = await screen.findByRole("region", { name: "Team colour key" });
    const newlyLoadedReport: PositionTreeNode = {
      ...orgChart[0]!.reports[0]!,
      id: "00000000-0000-7000-8000-000000000010",
      team: { id: "00000000-0000-7000-8000-000000000016", name: "Analytics", colour: "#abcdef" },
      reportCount: 0,
      reports: [],
    };

    act(() =>
      graphBoundary.onReportsLoaded.at(-1)?.(
        [newlyLoadedReport],
        newlyLoadedReport.managerPositionId!,
      ),
    );

    expect(
      within(key)
        .getAllByRole("listitem")
        .map((item) => item.textContent),
    ).toEqual(["Analytics", "Platform"]);
    expect(within(key).getByRole("img", { name: "Analytics colour: #abcdef" })).toHaveStyle({
      backgroundColor: "#abcdef",
    });
  });

  it("renders one complete accessible hierarchy containing every root and descendant", async () => {
    renderOrgChart(jsonResponse(orgChart));

    const hierarchy = await screen.findByRole("list", { name: "Organisation reporting hierarchy" });
    expect(screen.getAllByRole("list", { name: "Organisation reporting hierarchy" })).toHaveLength(
      1,
    );
    const [grace, margaret, katherine, dorothy] = within(hierarchy).getAllByRole("listitem");
    expect(grace.querySelector(":scope > span")).toHaveTextContent(
      "Grace Hopper, contractor, supplier External Partners Ltd, Director, grace@example.com",
    );
    expect(margaret.querySelector(":scope > span")).toHaveTextContent(
      "Margaret Hamilton, Engineering Lead, margaret@example.com",
    );
    expect(katherine.querySelector(":scope > span")).toHaveTextContent(
      "Katherine Johnson, Engineer, katherine@example.com",
    );
    expect(dorothy.querySelector(":scope > span")).toHaveTextContent(
      "Dorothy Vaughan, Manager, dorothy@example.com",
    );
    expect(grace).toContainElement(margaret);
    expect(margaret).toContainElement(katherine);
    expect(grace).not.toContainElement(dorothy);
    expect(
      within(grace).getByRole("link", { name: "View profile for Grace Hopper" }),
    ).toHaveAttribute("href", `/directory/people/${orgChart[0].occupant!.id}`);
    expect(
      within(margaret).getByRole("link", { name: "View profile for Margaret Hamilton" }),
    ).toHaveAttribute("href", `/directory/people/${orgChart[0].reports[0].occupant!.id}`);
  });

  it("reveals the accessible hierarchy when Tab reaches a profile link and activates it with Enter", async () => {
    const user = userEvent.setup();
    renderOrgChart(jsonResponse(orgChart));
    const hierarchy = await screen.findByRole("list", { name: "Organisation reporting hierarchy" });
    const profileLink = within(hierarchy).getByRole("link", {
      name: "View profile for Grace Hopper",
    });

    for (let step = 0; step < 20 && document.activeElement !== profileLink; step += 1) {
      await user.tab();
    }

    expect(profileLink).toHaveFocus();
    expect(hierarchy).toHaveStyle({
      position: "relative",
      width: "auto",
      height: "auto",
      clip: "auto",
    });
    await user.keyboard("{Enter}");
    expect(screen.getByLabelText("Current URL")).toHaveTextContent(
      `/directory/people/${orgChart[0].occupant!.id}`,
    );
  });

  it("does not expose a directory profile link for a vacant accessible-tree node", async () => {
    const vacant: PositionTreeNode = {
      ...orgChart[0],
      occupancy: "VACANT",
      occupant: null,
      reports: [],
      reportCount: 0,
    };
    renderOrgChart(jsonResponse([vacant]));

    const hierarchy = await screen.findByRole("list", { name: "Organisation reporting hierarchy" });
    expect(within(hierarchy).queryByRole("link", { name: /View profile/ })).toBeNull();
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

    expect(
      await screen.findByRole("progressbar", { name: "Loading org chart" }),
    ).toBeInTheDocument();
  });

  it("shows an empty state when no users exist", async () => {
    renderOrgChart(jsonResponse([]));

    expect(await screen.findByText("No positions found.")).toBeInTheDocument();
    expect(screen.queryByRole("region", { name: "Organisation reporting forest" })).toBeNull();
  });

  it("shows an error when the request is unsuccessful", async () => {
    renderOrgChart(jsonResponse({}, 500));

    expect(await screen.findByRole("alert")).toHaveTextContent(
      "We couldn’t load the org chart. Please try again.",
    );
  });

  it("passes validated team colours and emails to the graph model", async () => {
    renderOrgChart(jsonResponse(orgChart));
    await screen.findByRole("region", { name: "Organisation reporting forest" });

    expect(graphBoundary.roots[0]).toEqual(orgChart);
    expect(graphBoundary.roots[0]?.[0]).toMatchObject({
      occupant: {
        email: "grace@example.com",
      },
      team: { colour: "#123456" },
      jobRole: { name: "Director" },
    });
  });

  it("loads only the direct focused URL, hydrates its selection, and exposes every descendant", async () => {
    const fetchMock = renderOrgChart(
      jsonResponse(orgChart[0]),
      "/org-chart?userId=00000000-0000-7000-8000-000000000014",
    );
    const hierarchy = await screen.findByRole("list", { name: "Organisation reporting hierarchy" });
    expect(within(hierarchy).getAllByRole("listitem")).toHaveLength(3);
    expect(within(hierarchy).getByText(/Katherine Johnson/)).toBeInTheDocument();
    expect(screen.getByRole("combobox")).toHaveValue("Grace Hopper");
    expect(graphBoundary.focusedUserIds).toEqual(["00000000-0000-7000-8000-000000000014"]);
    expect(graphBoundary.loadReports).toEqual([undefined]);
    expect(
      fetchMock.mock.calls
        .map(([input]) => requestPath(input))
        .filter((path) => path.startsWith("/api/org-chart")),
    ).toEqual(["/api/org-chart/focused-user/00000000-0000-7000-8000-000000000014"]);
  });

  it("loads and hydrates a direct team URL as a forest without treating either root as a focused user", async () => {
    const fetchMock = renderOrgChart((path) => {
      if (path === "/api/teams/0199aabb-5678-7abc-8def-012345678017")
        return jsonResponse(teamSearchOption);
      if (path === "/api/org-chart/focused-team/0199aabb-5678-7abc-8def-012345678017")
        return jsonResponse(teamForest);
      return jsonResponse({}, 404);
    }, "/org-chart?teamId=0199aabb-5678-7abc-8def-012345678017");

    const hierarchy = await screen.findByRole("list", { name: "Organisation reporting hierarchy" });
    await waitFor(() =>
      expect(screen.getByRole("combobox", { name: "Team name" })).toHaveValue("Platform"),
    );
    expect(screen.getByRole("radio", { name: "Team" })).toBeChecked();
    expect(
      within(hierarchy)
        .getAllByRole("listitem")
        .map((item) => item.textContent),
    ).toEqual([expect.stringContaining("Alice Example"), expect.stringContaining("Carol Example")]);
    expect(
      graphBoundary.roots.at(-1)?.map(({ id, managerPositionId }) => ({ id, managerPositionId })),
    ).toEqual([
      { id: "00000000-0000-7000-8000-000000000001", managerPositionId: null },
      {
        id: "00000000-0000-7000-8000-000000000003",
        managerPositionId: "00000000-0000-7000-8000-000000000002",
      },
    ]);
    expect(graphBoundary.focusedUserIds.at(-1)).toBeUndefined();
    expect(graphBoundary.initialExpansion.at(-1)).toBe("all");
    expect(graphBoundary.loadReports.at(-1)).toBeUndefined();
    expect(chartPaths(fetchMock)).toEqual([
      "/api/org-chart/focused-team/0199aabb-5678-7abc-8def-012345678017",
    ]);
  });

  it("shows a named empty state for a known team with no users", async () => {
    renderOrgChart(
      (path) =>
        path === "/api/teams/0199aabb-5678-7abc-8def-012345678017"
          ? jsonResponse(teamSearchOption)
          : jsonResponse([]),
      "/org-chart?teamId=0199aabb-5678-7abc-8def-012345678017",
    );

    expect(await screen.findByText("No positions found in Platform.")).toBeInTheDocument();
    expect(screen.getByRole("combobox", { name: "Team name" })).toHaveValue("Platform");
    expect(screen.queryByRole("region", { name: "Organisation reporting forest" })).toBeNull();
  });

  it("keeps an empty team pending until its name is hydrated", async () => {
    const team = deferredResponse();
    renderOrgChart(
      (path) =>
        path === "/api/teams/0199aabb-5678-7abc-8def-012345678017"
          ? team.promise
          : jsonResponse([]),
      "/org-chart?teamId=0199aabb-5678-7abc-8def-012345678017",
    );

    expect(
      await screen.findByRole("progressbar", { name: "Loading org chart" }),
    ).toBeInTheDocument();
    expect(screen.queryByText("No positions found.")).toBeNull();
    await act(async () => team.resolve(jsonResponse(teamSearchOption)));
    expect(await screen.findByText("No positions found in Platform.")).toBeInTheDocument();
  });

  it("errors a URL containing both focus parameters without requesting a chart", async () => {
    const fetchMock = renderOrgChart(
      jsonResponse(orgChart),
      "/org-chart?view=compact&userId=00000000-0000-7000-8000-000000000001&teamId=0199aabb-5678-7abc-8def-012345678017",
    );

    expect(await screen.findByRole("alert")).toHaveTextContent(
      /Choose one user, position, or team/i,
    );
    expect(chartPaths(fetchMock)).toEqual([]);
    expect(
      fetchMock.mock.calls.some(([input]) => requestPath(input).startsWith("/api/teams/")),
    ).toBe(false);
    expect(screen.getByRole("link", { name: "Reset search" })).toHaveAttribute(
      "href",
      "/org-chart?view=compact",
    );
  });

  it("reports a direct team hydration failure and hides both chart representations", async () => {
    renderOrgChart(
      (path) =>
        path === "/api/teams/0199aabb-5678-7abc-8def-012345678017"
          ? jsonResponse({}, 500)
          : jsonResponse(teamForest),
      "/org-chart?teamId=0199aabb-5678-7abc-8def-012345678017",
    );

    expect(await screen.findByRole("alert")).toHaveTextContent(
      /couldn’t load the focused org chart/i,
    );
    expect(screen.queryByRole("region", { name: "Organisation reporting forest" })).toBeNull();
    expect(screen.queryByRole("list", { name: "Organisation reporting hierarchy" })).toBeNull();
  });

  it("searches for a team and navigates with teamId while preserving unrelated parameters", async () => {
    const fetchMock = renderOrgChart((path) => {
      if (path === "/api/teams/search") return jsonResponse([teamSearchOption]);
      if (path === "/api/teams/0199aabb-5678-7abc-8def-012345678017")
        return jsonResponse(teamSearchOption);
      if (path === "/api/org-chart/focused-team/0199aabb-5678-7abc-8def-012345678017")
        return jsonResponse(teamForest);
      return jsonResponse(orgChart);
    }, "/org-chart?view=compact");
    await screen.findByRole("list", { name: "Organisation reporting hierarchy" });

    fireEvent.click(screen.getByRole("radio", { name: "Team" }));
    await choosePlatform();

    await waitFor(() =>
      expect(screen.getByLabelText("Current URL")).toHaveTextContent(
        "/org-chart?view=compact&teamId=0199aabb-5678-7abc-8def-012345678017",
      ),
    );
    expect(
      await screen.findByRole("list", { name: "Organisation reporting hierarchy" }),
    ).toHaveTextContent("Carol Example");
    expect(chartPaths(fetchMock)).toContain(
      "/api/org-chart/focused-team/0199aabb-5678-7abc-8def-012345678017",
    );
  });

  it("hydrates a nested focused user without replacing later edits with the loaded display name", async () => {
    renderOrgChart(
      jsonResponse(orgChart[0]),
      "/org-chart?userId=00000000-0000-7000-8000-000000000004",
    );
    await screen.findByRole("list", { name: "Organisation reporting hierarchy" });
    expect(screen.getByRole("combobox")).toHaveValue("Margaret Hamilton");
    fireEvent.change(screen.getByRole("combobox"), { target: { value: "Ma" } });
    expect(screen.getByRole("combobox")).toHaveValue("Ma");
    expect(screen.queryByRole("button", { name: "Search" })).toBeNull();
  });

  it("resolves an uppercase UUID direct link against lowercase response identifiers", async () => {
    const userId = "abcdefab-1234-5678-90ab-abcdef123456";
    const focusedTree = {
      ...orgChart[0],
      reports: [
        {
          ...orgChart[0].reports[0],
          id: userId,
          occupant: { ...orgChart[0].reports[0].occupant!, id: userId },
          reports: [],
        },
      ],
    };
    const fetchMock = renderOrgChart(
      jsonResponse(focusedTree),
      `/org-chart?userId=${userId.toUpperCase()}`,
    );

    await screen.findByRole("list", { name: "Organisation reporting hierarchy" });

    expect(screen.getByRole("combobox")).toHaveValue("Margaret Hamilton");
    expect(screen.queryByRole("button", { name: "Search" })).toBeNull();
    expect(graphBoundary.focusedUserIds).toEqual([userId]);
    expect(chartPaths(fetchMock)).toEqual([`/api/org-chart/focused-user/${userId}`]);
    expect(screen.getByLabelText("Current URL")).toHaveTextContent(
      `/org-chart?userId=${userId.toUpperCase()}`,
    );
  });

  it.each([
    "NOT-A-UUID",
    "",
    " ABCDEFAB-1234-5678-90AB-ABCDEF123456 ",
    "ABCDEFAB-1234-5678-90AB-ABCDEF123456\n",
  ])("preserves malformed focused URL input %j for backend validation", async (userId) => {
    const fetchMock = renderOrgChart(
      jsonResponse({}, 400),
      `/org-chart?userId=${encodeURIComponent(userId)}`,
    );

    expect(await screen.findByRole("alert")).toHaveTextContent(
      /couldn’t load the focused org chart/i,
    );
    expect(chartPaths(fetchMock)).toEqual([
      `/api/org-chart/focused-user/${encodeURIComponent(userId)}`,
    ]);
    expect(screen.getByRole("link", { name: "Reset search" })).toBeInTheDocument();
    expect(screen.queryByRole("list", { name: "Organisation reporting hierarchy" })).toBeNull();
  });

  it("pushes autocomplete selection into history while preserving other parameters and reloads Back and Forward views", async () => {
    const fetchMock = renderOrgChart((path) => {
      if (path === "/api/directory/people") return jsonResponse(directorySearchPage);
      return jsonResponse(path === "/api/org-chart/default" ? orgChart : orgChart[0]);
    }, "/org-chart?view=compact");
    await screen.findByRole("list", { name: "Organisation reporting hierarchy" });
    expect(screen.getByLabelText("Current URL")).toHaveTextContent("/org-chart?view=compact");
    expect(chartPaths(fetchMock)).toEqual(["/api/org-chart/default"]);
    await chooseMargaret();
    await waitFor(() =>
      expect(graphBoundary.focusedUserIds.at(-1)).toBe("00000000-0000-7000-8000-000000000004"),
    );
    expect(screen.getByLabelText("Current URL")).toHaveTextContent(
      "/org-chart?view=compact&userId=00000000-0000-7000-8000-000000000004",
    );
    fireEvent.click(screen.getByRole("button", { name: "Back" }));
    await waitFor(() => expect(chartPaths(fetchMock)).toHaveLength(3));
    await waitFor(() => expect(graphBoundary.focusedUserIds.at(-1)).toBeUndefined());
    expect(screen.getByRole("combobox")).toHaveValue("");
    fireEvent.click(screen.getByRole("button", { name: "Forward" }));
    await waitFor(() =>
      expect(graphBoundary.focusedUserIds.at(-1)).toBe("00000000-0000-7000-8000-000000000004"),
    );
    expect(screen.getByRole("combobox")).toHaveValue("Margaret Hamilton");
    expect(chartPaths(fetchMock)).toEqual([
      "/api/org-chart/default",
      "/api/org-chart/focused-user/00000000-0000-7000-8000-000000000004",
      "/api/org-chart/default",
      "/api/org-chart/focused-user/00000000-0000-7000-8000-000000000004",
    ]);
  });

  it.each(["request", "decoder", "render"])(
    "replaces both focused chart representations on %s failure",
    async (failure) => {
      const payload = failure === "decoder" ? { broken: true } : orgChart[0];
      renderOrgChart(
        jsonResponse(payload, failure === "request" ? 500 : 200),
        "/org-chart?userId=00000000-0000-7000-8000-000000000004",
      );
      if (failure === "render") {
        fireEvent.click(await screen.findByRole("button", { name: "Simulate graph error" }));
      }
      expect(await screen.findByRole("alert")).toHaveTextContent(
        /couldn’t load the focused org chart/i,
      );
      expect(screen.getByRole("link", { name: "Reset search" })).toHaveAttribute(
        "href",
        "/org-chart",
      );
      expect(screen.queryByRole("region", { name: "Organisation reporting forest" })).toBeNull();
      expect(screen.queryByRole("list", { name: "Organisation reporting hierarchy" })).toBeNull();
    },
  );

  it.each(["request", "render"])(
    "retries the same selected user after a focused %s failure",
    async (failure) => {
      const retry = deferredResponse();
      let focusedRequests = 0;
      const fetchMock = renderOrgChart((path) => {
        if (path === "/api/directory/people") return jsonResponse(directorySearchPage);
        if (path === "/api/org-chart/default") return jsonResponse(orgChart);
        if (++focusedRequests === 1)
          return jsonResponse(
            failure === "request" ? {} : orgChart[0],
            failure === "request" ? 500 : 200,
          );
        return retry.promise;
      }, "/org-chart?view=compact");
      await screen.findByRole("list", { name: "Organisation reporting hierarchy" });
      await chooseMargaret();
      if (failure === "render") {
        fireEvent.click(await screen.findByRole("button", { name: "Simulate graph error" }));
      }
      await screen.findByRole("alert");
      expect(screen.getByRole("combobox")).toHaveValue("Margaret Hamilton");

      await chooseMargaret();

      expect(
        await screen.findByRole("progressbar", { name: "Loading org chart" }),
      ).toBeInTheDocument();
      expect(screen.getByRole("combobox")).toBeDisabled();
      expect(screen.queryByRole("alert")).toBeNull();
      expect(screen.queryByRole("list", { name: "Organisation reporting hierarchy" })).toBeNull();
      await act(async () => retry.resolve(jsonResponse(orgChart[0])));
      expect(
        await screen.findByRole("list", { name: "Organisation reporting hierarchy" }),
      ).toHaveTextContent("Margaret Hamilton");
      expect(
        screen.getByRole("region", { name: "Organisation reporting forest" }),
      ).toBeInTheDocument();
      expect(chartPaths(fetchMock)).toEqual([
        "/api/org-chart/default",
        "/api/org-chart/focused-user/00000000-0000-7000-8000-000000000004",
        "/api/org-chart/focused-user/00000000-0000-7000-8000-000000000004",
      ]);
      expect(screen.getByLabelText("Current URL")).toHaveTextContent(
        "/org-chart?view=compact&userId=00000000-0000-7000-8000-000000000004",
      );
    },
  );

  it("retains a locally selected name after failure and Reset loads a fresh full chart with other parameters intact", async () => {
    const freshFull = deferredResponse();
    let fullRequests = 0;
    const fetchMock = renderOrgChart((path) => {
      if (path === "/api/directory/people") return jsonResponse(directorySearchPage);
      if (path === "/api/org-chart/default")
        return ++fullRequests === 1 ? jsonResponse(orgChart) : freshFull.promise;
      return jsonResponse({}, 500);
    }, "/org-chart?view=compact");
    await screen.findByRole("list", { name: "Organisation reporting hierarchy" });
    await chooseMargaret();
    await screen.findByRole("alert");
    expect(screen.getByRole("combobox")).toHaveValue("Margaret Hamilton");
    fireEvent.click(screen.getByRole("link", { name: "Reset search" }));
    expect(
      await screen.findByRole("progressbar", { name: "Loading org chart" }),
    ).toBeInTheDocument();
    expect(screen.getByLabelText("Current URL")).toHaveTextContent("/org-chart?view=compact");
    expect(screen.getByRole("combobox")).toHaveValue("");
    expect(screen.getByRole("combobox")).toBeDisabled();
    expect(screen.queryByRole("list", { name: "Organisation reporting hierarchy" })).toBeNull();
    expect(chartPaths(fetchMock)).toEqual([
      "/api/org-chart/default",
      "/api/org-chart/focused-user/00000000-0000-7000-8000-000000000004",
      "/api/org-chart/default",
    ]);
    await act(async () => freshFull.resolve(jsonResponse([orgChart[1]])));
    const hierarchy = await screen.findByRole("list", { name: "Organisation reporting hierarchy" });
    expect(within(hierarchy).getAllByRole("listitem")).toHaveLength(1);
    expect(hierarchy).toHaveTextContent("Dorothy Vaughan");
    fireEvent.click(screen.getByRole("button", { name: "Back" }));
    await screen.findByRole("alert");
    expect(chartPaths(fetchMock).at(-1)).toBe(
      "/api/org-chart/focused-user/00000000-0000-7000-8000-000000000004",
    );
  });

  it("allows Reset during focused loading and ignores the obsolete focused completion", async () => {
    const focused = deferredResponse();
    const full = deferredResponse();
    const fetchMock = renderOrgChart(
      (path) => (path === "/api/org-chart/default" ? full.promise : focused.promise),
      "/org-chart?userId=00000000-0000-7000-8000-000000000004&view=compact",
    );
    await screen.findByRole("progressbar", { name: "Loading org chart" });
    fireEvent.click(screen.getByRole("link", { name: "Reset search" }));
    await waitFor(() => expect(chartPaths(fetchMock)).toHaveLength(2));
    await act(async () => full.resolve(jsonResponse([orgChart[1]])));
    await screen.findByRole("list", { name: "Organisation reporting hierarchy" });
    await act(async () => focused.resolve(jsonResponse(orgChart[0])));
    expect(
      screen.getByRole("list", { name: "Organisation reporting hierarchy" }),
    ).toHaveTextContent("Dorothy Vaughan");
    expect(screen.queryByText(/Katherine Johnson/)).toBeNull();
    expect(screen.getByRole("combobox")).toHaveValue("");
    expect(graphBoundary.focusedUserIds).toEqual([undefined]);
  });

  it("does not restore a previously loaded full chart when Reset interrupts a pending focus", async () => {
    const focused = deferredResponse();
    const reset = deferredResponse();
    let fullRequests = 0;
    renderOrgChart((path) => {
      if (path === "/api/directory/people") return jsonResponse(directorySearchPage);
      if (path === "/api/org-chart/default")
        return ++fullRequests === 1 ? jsonResponse(orgChart) : reset.promise;
      return focused.promise;
    });
    await screen.findByRole("list", { name: "Organisation reporting hierarchy" });
    await chooseMargaret();
    await screen.findByRole("progressbar", { name: "Loading org chart" });
    expect(screen.getByRole("combobox")).toBeDisabled();
    fireEvent.click(screen.getByRole("link", { name: "Reset search" }));
    await waitFor(() => expect(fullRequests).toBe(2));
    expect(screen.getByRole("progressbar", { name: "Loading org chart" })).toBeInTheDocument();
    expect(screen.queryByRole("list", { name: "Organisation reporting hierarchy" })).toBeNull();
    await act(async () => focused.resolve(jsonResponse(orgChart[0])));
    expect(screen.getByRole("progressbar", { name: "Loading org chart" })).toBeInTheDocument();
    await act(async () => reset.resolve(jsonResponse([orgChart[1]])));
    expect(
      await screen.findByRole("list", { name: "Organisation reporting hierarchy" }),
    ).toHaveTextContent("Dorothy Vaughan");
  });

  it("switches mode during a pending focus, retains its label, and ignores the stale focused completion", async () => {
    const focused = deferredResponse();
    const reset = deferredResponse();
    let fullRequests = 0;
    const fetchMock = renderOrgChart((path) => {
      if (path === "/api/directory/people") return jsonResponse(directorySearchPage);
      if (path === "/api/teams/search") return jsonResponse([]);
      if (path === "/api/org-chart/default")
        return ++fullRequests === 1 ? jsonResponse(orgChart) : reset.promise;
      return focused.promise;
    }, "/org-chart?view=compact");
    await screen.findByRole("list", { name: "Organisation reporting hierarchy" });
    await chooseMargaret();
    await screen.findByRole("progressbar", { name: "Loading org chart" });

    fireEvent.click(screen.getByRole("radio", { name: "Team" }));

    expect(screen.getByRole("combobox", { name: "Team name" })).toHaveValue("Margaret Hamilton");
    expect(screen.getByLabelText("Current URL")).toHaveTextContent("/org-chart?view=compact");
    await waitFor(() =>
      expect(
        fetchMock.mock.calls.filter(([input]) => requestPath(input) === "/api/teams/search"),
      ).toHaveLength(1),
    );
    expect(
      fetchMock.mock.calls.filter(([input]) => requestPath(input) === "/api/directory/people"),
    ).toHaveLength(1);
    await act(async () => reset.resolve(jsonResponse([orgChart[1]])));
    await act(async () => focused.resolve(jsonResponse(orgChart[0])));
    expect(
      await screen.findByRole("list", { name: "Organisation reporting hierarchy" }),
    ).toHaveTextContent("Dorothy Vaughan");
    expect(screen.queryByText(/Katherine Johnson/)).toBeNull();
  });

  it("restores the radio mode across full, user, and team Back/Forward states", async () => {
    renderOrgChart((path) => {
      if (path === "/api/directory/people") return jsonResponse(directorySearchPage);
      if (path === "/api/teams/search") return jsonResponse([teamSearchOption]);
      if (path === "/api/teams/0199aabb-5678-7abc-8def-012345678017")
        return jsonResponse(teamSearchOption);
      if (path === "/api/org-chart/focused-team/0199aabb-5678-7abc-8def-012345678017")
        return jsonResponse(teamForest);
      return jsonResponse(path === "/api/org-chart/default" ? orgChart : orgChart[0]);
    });
    await screen.findByRole("list", { name: "Organisation reporting hierarchy" });
    await chooseMargaret();
    await waitFor(() =>
      expect(screen.getByLabelText("Current URL")).toHaveTextContent(
        "userId=00000000-0000-7000-8000-000000000004",
      ),
    );
    fireEvent.click(screen.getByRole("radio", { name: "Team" }));
    await waitFor(() =>
      expect(screen.getByLabelText("Current URL")).toHaveTextContent("/org-chart"),
    );
    await choosePlatform();
    await waitFor(() =>
      expect(screen.getByLabelText("Current URL")).toHaveTextContent(
        "teamId=0199aabb-5678-7abc-8def-012345678017",
      ),
    );

    fireEvent.click(screen.getByRole("button", { name: "Back" }));
    await waitFor(() => expect(screen.getByRole("radio", { name: "Team" })).toBeChecked());
    fireEvent.click(screen.getByRole("button", { name: "Back" }));
    await waitFor(() => expect(screen.getByRole("radio", { name: "User" })).toBeChecked());
    fireEvent.click(screen.getByRole("button", { name: "Forward" }));
    await waitFor(() => expect(screen.getByRole("radio", { name: "Team" })).toBeChecked());
    fireEvent.click(screen.getByRole("button", { name: "Forward" }));
    await waitFor(() =>
      expect(screen.getByLabelText("Current URL")).toHaveTextContent(
        "teamId=0199aabb-5678-7abc-8def-012345678017",
      ),
    );
    expect(screen.getByRole("radio", { name: "Team" })).toBeChecked();
  });

  it("keeps Team mode after an ordinary Reset", async () => {
    renderOrgChart((path) => {
      if (path === "/api/teams/0199aabb-5678-7abc-8def-012345678017")
        return jsonResponse(teamSearchOption);
      if (path === "/api/org-chart/focused-team/0199aabb-5678-7abc-8def-012345678017")
        return jsonResponse(teamForest);
      return jsonResponse(orgChart);
    }, "/org-chart?teamId=0199aabb-5678-7abc-8def-012345678017");
    await screen.findByRole("list", { name: "Organisation reporting hierarchy" });

    fireEvent.click(screen.getByRole("link", { name: "Reset search" }));

    await waitFor(() =>
      expect(screen.getByLabelText("Current URL")).toHaveTextContent("/org-chart"),
    );
    expect(screen.getByRole("radio", { name: "Team" })).toBeChecked();
    expect(screen.getByRole("combobox", { name: "Team name" })).toHaveValue("");
  });

  it("retries the same selected team after a focused request failure", async () => {
    let focusedRequests = 0;
    renderOrgChart((path) => {
      if (path === "/api/teams/search") return jsonResponse([teamSearchOption]);
      if (path === "/api/teams/0199aabb-5678-7abc-8def-012345678017")
        return jsonResponse(teamSearchOption);
      if (path === "/api/org-chart/focused-team/0199aabb-5678-7abc-8def-012345678017") {
        focusedRequests += 1;
        return focusedRequests === 1 ? jsonResponse({}, 500) : jsonResponse(teamForest);
      }
      return jsonResponse(orgChart);
    }, "/org-chart?teamId=0199aabb-5678-7abc-8def-012345678017");
    await screen.findByRole("alert");

    await choosePlatform();

    expect(
      await screen.findByRole("list", { name: "Organisation reporting hierarchy" }),
    ).toHaveTextContent("Carol Example");
    expect(focusedRequests).toBe(2);
  });

  it("retries failed team metadata with the same locally selected team", async () => {
    let teamRequests = 0;
    renderOrgChart((path) => {
      if (path === "/api/teams/search") return jsonResponse([teamSearchOption]);
      if (path === "/api/teams/0199aabb-5678-7abc-8def-012345678017") {
        teamRequests += 1;
        return teamRequests === 1 ? jsonResponse({}, 500) : jsonResponse(teamSearchOption);
      }
      if (path === "/api/org-chart/focused-team/0199aabb-5678-7abc-8def-012345678017")
        return jsonResponse(teamForest);
      return jsonResponse(orgChart);
    });
    await screen.findByRole("list", { name: "Organisation reporting hierarchy" });
    fireEvent.click(screen.getByRole("radio", { name: "Team" }));
    await choosePlatform();
    await screen.findByRole("alert");

    await choosePlatform();

    expect(
      await screen.findByRole("list", { name: "Organisation reporting hierarchy" }),
    ).toHaveTextContent("Carol Example");
    expect(teamRequests).toBe(2);
  });
});

const searchOption = {
  personId: "00000000-0000-7000-8000-000000000004",
  friendlyName: "Margaret Hamilton",
  fullName: "Margaret Hamilton",
  jobRole: "Engineering Lead",
  team: "Platform",
  positionId: "00000000-0000-7000-8000-000000000004",
  snippet: null,
};
const directorySearchPage = {
  page: 0,
  people: [searchOption],
  size: 20,
  totalElements: 1,
  totalPages: 1,
};

const teamSearchOption = {
  id: "0199aabb-5678-7abc-8def-012345678017",
  name: "Platform",
  colour: "#123456",
};

const teamForest: PositionTreeNode[] = [
  {
    id: "00000000-0000-7000-8000-000000000001",
    occupancy: "OCCUPIED",
    occupant: {
      id: "00000000-0000-7000-8000-000000000001",
      fullName: "Alice Example",
      email: "alice@example.com",
      supplierName: null,
    },
    managerPositionId: null,
    team: teamSearchOption,
    jobRole: { id: "20000000-0000-7000-8000-000000000001", name: "Engineer" },
    reportCount: 0,
    reports: [],
  },
  {
    id: "00000000-0000-7000-8000-000000000003",
    occupancy: "OCCUPIED",
    occupant: {
      id: "00000000-0000-7000-8000-000000000003",
      fullName: "Carol Example",
      email: "carol@example.com",
      supplierName: null,
    },
    managerPositionId: "00000000-0000-7000-8000-000000000002",
    team: teamSearchOption,
    jobRole: { id: "20000000-0000-7000-8000-000000000001", name: "Engineer" },
    reportCount: 0,
    reports: [],
  },
];

async function chooseMargaret() {
  fireEvent.change(screen.getByRole("combobox"), { target: { value: "Marg" } });
  fireEvent.click(
    await screen.findByRole("option", { name: /Margaret Hamilton.*Engineering Lead.*Platform/i }),
  );
}

async function choosePlatform() {
  fireEvent.change(screen.getByRole("combobox", { name: "Team name" }), {
    target: { value: "Pla" },
  });
  fireEvent.click(await screen.findByRole("option", { name: /Platform.*#123456/i }));
}

function chartPaths(fetchMock: ReturnType<typeof vi.fn>): string[] {
  return fetchMock.mock.calls
    .map(([input]) => requestPath(input))
    .filter((path) => path.startsWith("/api/org-chart"));
}

function deferredResponse() {
  let resolve!: (response: Response) => void;
  const promise = new Promise<Response>((resolver) => {
    resolve = resolver;
  });
  return { promise, resolve };
}
