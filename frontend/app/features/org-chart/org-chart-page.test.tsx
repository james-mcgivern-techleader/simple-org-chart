import { act, fireEvent, screen, waitFor, within } from "@testing-library/react";
import { MemoryRouter, useLocation, useNavigate } from "react-router";
import { afterEach, describe, expect, it, vi } from "vitest";

import { AuthBoundary } from "../../auth/auth-boundary";
import { SessionProvider } from "../../auth/session-context";
import { renderWithTheme } from "../../test/render";
import type { LoadOrgChartResult } from "./api";
import type { UserTreeNode } from "./model";

const graphBoundary = vi.hoisted(() => ({
  roots: [] as UserTreeNode[][],
  focusedUserIds: [] as (string | undefined)[],
  initialExpansion: [] as ("progressive" | "all" | undefined)[],
  loadReports: [] as (((managerId: string, signal: AbortSignal) => Promise<LoadOrgChartResult>) | undefined)[],
  onReportsLoaded: [] as (((reports: UserTreeNode[]) => void) | undefined)[],
}));

vi.mock("./graph", () => ({
  OrgChartGraph: ({
    roots,
    onRenderError,
    focusedUserId,
    initialExpansion,
    loadReports,
    onReportsLoaded,
  }: {
    roots: UserTreeNode[];
    onRenderError: () => void;
    focusedUserId?: string;
    initialExpansion?: "progressive" | "all";
    loadReports?: (managerId: string, signal: AbortSignal) => Promise<LoadOrgChartResult>;
    onReportsLoaded?: (reports: UserTreeNode[]) => void;
  }) => {
    graphBoundary.roots.push(roots);
    graphBoundary.focusedUserIds.push(focusedUserId);
    graphBoundary.initialExpansion.push(initialExpansion);
    graphBoundary.loadReports.push(loadReports);
    graphBoundary.onReportsLoaded.push(onReportsLoaded);
    return (
      <section aria-label="Organisation reporting forest" role="region">
        <button onClick={onRenderError} type="button">Simulate graph error</button>
      </section>
    );
  },
}));

import { OrgChartPage } from "./org-chart-page";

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
    supplierName: "External Partners Ltd",
    managerId: null,
    team: { id: "team-platform", name: "Platform", colour: "#123456" },
    jobRole: { id: "role-director", name: "Director" },
    roles: ["USER"],
    reportCount: 1,
    reports: [
      {
        id: "child-1",
        fullName: "Margaret Hamilton",
        email: "margaret@example.com",
        supplierName: null,
        managerId: "root-1",
        team: null,
        jobRole: { id: "role-lead", name: "Engineering Lead" },
        roles: ["USER"],
        reportCount: 1,
        reports: [
          {
            id: "grandchild-1",
            fullName: "Katherine Johnson",
            email: "katherine@example.com",
            supplierName: null,
            managerId: "child-1",
            team: null,
            jobRole: null,
            roles: ["USER"],
            reportCount: 0,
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
    supplierName: null,
    managerId: null,
    team: null,
    jobRole: { id: "role-manager", name: "Manager" },
    roles: ["USER", "ADMIN"],
    reportCount: 0,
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

function LocationObserver() {
  const location = useLocation();
  const navigate = useNavigate();
  return <>
    <output aria-label="Current URL">{location.pathname}{location.search}</output>
    <button onClick={() => navigate(-1)}>Back</button>
    <button onClick={() => navigate(1)}>Forward</button>
  </>;
}

function renderOrgChart(
  chartResponse: Response | Promise<Response> | ((path: string) => Response | Promise<Response>),
  initialEntry = "/org-chart",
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
    return Promise.resolve(typeof chartResponse === "function" ? chartResponse(path) : chartResponse);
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
    graphBoundary.initialExpansion.length = 0;
    graphBoundary.loadReports.length = 0;
    graphBoundary.onReportsLoaded.length = 0;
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

    const chartRequests = fetchMock.mock.calls.filter(([input]) => requestPath(input) === "/api/org-chart/default");
    expect(chartRequests).toHaveLength(1);
    expect(fetchMock.mock.calls.some(([input]) => requestPath(input) === "/api/users/tree")).toBe(false);
    expect(fetchMock.mock.calls.some(([input]) => requestPath(input) === "/api/teams")).toBe(false);
  });

  it("wires the authenticated direct-report loader only for the default chart", async () => {
    const fetchMock = renderOrgChart((path) => path === "/api/org-chart/default"
      ? jsonResponse(orgChart)
      : jsonResponse([]));
    await screen.findByRole("region", { name: "Organisation reporting forest" });
    const loadReports = graphBoundary.loadReports.at(-1);
    const controller = new AbortController();

    expect(loadReports).toEqual(expect.any(Function));
    await expect(loadReports?.("manager/id ?", controller.signal)).resolves.toEqual({
      status: "success",
      roots: [],
    });
    expect(chartPaths(fetchMock)).toEqual([
      "/api/org-chart/default",
      "/api/org-chart/managers/manager%2Fid%20%3F/reports",
    ]);
  });

  it("shows an alphabetical team colour key beneath the chart without duplicate teams", async () => {
    const chartWithRepeatedTeams: UserTreeNode[] = [
      {
        ...orgChart[0],
        reports: [
          {
            ...orgChart[0].reports[0],
            team: { id: "team-platform", name: "Platform", colour: "#123456" },
          },
        ],
      },
      {
        ...orgChart[1],
        team: { id: "team-analytics", name: "Analytics", colour: "#abcdef" },
      },
    ];
    renderOrgChart(jsonResponse(chartWithRepeatedTeams));

    const chart = await screen.findByRole("region", { name: "Organisation reporting forest" });
    const key = screen.getByRole("region", { name: "Team colour key" });
    expect(chart.compareDocumentPosition(key) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
    expect(within(key).getAllByRole("listitem")).toHaveLength(2);
    expect(within(key).getAllByRole("listitem").map((item) => item.textContent)).toEqual([
      "Analytics",
      "Platform",
    ]);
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

  it("shows the full organisation from a focused view and preserves unrelated parameters", async () => {
    const fetchMock = renderOrgChart((path) => {
      if (path === "/api/org-chart/focused-user/child-1") return jsonResponse(orgChart[0]);
      if (path === "/api/org-chart") return jsonResponse(orgChart);
      return jsonResponse({}, 404);
    }, "/org-chart?view=compact&userId=child-1");
    const chart = await screen.findByRole("region", { name: "Organisation reporting forest" });
    const controls = screen.getByRole("region", { name: "Org chart controls" });
    const showFullOrg = within(controls).getByRole("link", { name: "Show full org" });

    expect(chart.compareDocumentPosition(controls) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
    expect(showFullOrg).toHaveAttribute("href", "/org-chart?view=compact&full=true");
    fireEvent.click(showFullOrg);

    await waitFor(() => expect(screen.getByLabelText("Current URL"))
      .toHaveTextContent("/org-chart?view=compact&full=true"));
    await waitFor(() => expect(chartPaths(fetchMock)).toEqual([
      "/api/org-chart/focused-user/child-1",
      "/api/org-chart",
    ]));
    expect(graphBoundary.initialExpansion.at(-1)).toBe("all");
    expect(graphBoundary.focusedUserIds.at(-1)).toBeUndefined();
    expect(screen.queryByRole("link", { name: "Show full org" })).toBeNull();
  });

  it("right-aligns the full-org link when there is no team key", async () => {
    renderOrgChart(jsonResponse([orgChart[1]]));

    await screen.findByRole("region", { name: "Organisation reporting forest" });
    const controls = screen.getByRole("region", { name: "Org chart controls" });
    const link = within(controls).getByRole("link", { name: "Show full org" });

    expect(screen.queryByRole("region", { name: "Team colour key" })).toBeNull();
    expect(link.parentElement).toHaveStyle({ marginLeft: "auto" });
  });

  it("leaves full-org mode when a user is selected", async () => {
    const fetchMock = renderOrgChart((path) => {
      if (path === "/api/users/search") return jsonResponse([searchOption]);
      if (path === "/api/org-chart/focused-user/child-1") return jsonResponse(orgChart[0]);
      return jsonResponse(orgChart);
    }, "/org-chart?view=compact&full=true");
    await screen.findByRole("list", { name: "Organisation reporting hierarchy" });

    await chooseMargaret();

    await waitFor(() => expect(screen.getByLabelText("Current URL"))
      .toHaveTextContent("/org-chart?view=compact&userId=child-1"));
    expect(chartPaths(fetchMock)).toEqual([
      "/api/org-chart",
      "/api/org-chart/focused-user/child-1",
    ]);
  });

  it("updates the team colour key when expanded reports introduce a team", async () => {
    renderOrgChart(jsonResponse(orgChart));
    const key = await screen.findByRole("region", { name: "Team colour key" });
    const newlyLoadedReport: UserTreeNode = {
      ...orgChart[0]!.reports[0]!,
      id: "new-report",
      team: { id: "team-analytics", name: "Analytics", colour: "#abcdef" },
      reportCount: 0,
      reports: [],
    };

    act(() => graphBoundary.onReportsLoaded.at(-1)?.([newlyLoadedReport]));

    expect(within(key).getAllByRole("listitem").map((item) => item.textContent)).toEqual([
      "Analytics",
      "Platform",
    ]);
    expect(within(key).getByRole("img", { name: "Analytics colour: #abcdef" })).toHaveStyle({
      backgroundColor: "#abcdef",
    });
  });

  it("renders one complete accessible hierarchy containing every root and descendant", async () => {
    renderOrgChart(jsonResponse(orgChart));

    const hierarchy = await screen.findByRole("list", { name: "Organisation reporting hierarchy" });
    expect(screen.getAllByRole("list", { name: "Organisation reporting hierarchy" })).toHaveLength(1);
    const [grace, margaret, katherine, dorothy] = within(hierarchy).getAllByRole("listitem");
    expect(grace.querySelector(":scope > span")).toHaveTextContent(
      "Grace Hopper, contractor, supplier External Partners Ltd, Director, grace@example.com",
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

  it("shows an error when the request is unsuccessful", async () => {
    renderOrgChart(jsonResponse({}, 500));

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

  it("loads only the direct focused URL, hydrates its selection, and exposes every descendant", async () => {
    const fetchMock = renderOrgChart(jsonResponse(orgChart[0]), "/org-chart?userId=root-1");
    const hierarchy = await screen.findByRole("list", { name: "Organisation reporting hierarchy" });
    expect(within(hierarchy).getAllByRole("listitem")).toHaveLength(3);
    expect(within(hierarchy).getByText(/Katherine Johnson/)).toBeInTheDocument();
    expect(screen.getByRole("combobox")).toHaveValue("Grace Hopper");
    expect(graphBoundary.focusedUserIds).toEqual(["root-1"]);
    expect(graphBoundary.loadReports).toEqual([undefined]);
    expect(fetchMock.mock.calls.map(([input]) => requestPath(input)).filter((path) => path.startsWith("/api/org-chart")))
      .toEqual(["/api/org-chart/focused-user/root-1"]);
  });

  it("loads and hydrates a direct team URL as a forest without treating either root as a focused user", async () => {
    const fetchMock = renderOrgChart((path) => {
      if (path === "/api/teams/team-platform") return jsonResponse(teamSearchOption);
      if (path === "/api/org-chart/focused-team/team-platform") return jsonResponse(teamForest);
      return jsonResponse({}, 404);
    }, "/org-chart?teamId=team-platform");

    const hierarchy = await screen.findByRole("list", { name: "Organisation reporting hierarchy" });
    await waitFor(() => expect(screen.getByRole("combobox", { name: "Team name" })).toHaveValue("Platform"));
    expect(screen.getByRole("radio", { name: "Team" })).toBeChecked();
    expect(within(hierarchy).getAllByRole("listitem").map((item) => item.textContent)).toEqual([
      expect.stringContaining("Alice Example"),
      expect.stringContaining("Carol Example"),
    ]);
    expect(graphBoundary.roots.at(-1)?.map(({ id, managerId }) => ({ id, managerId }))).toEqual([
      { id: "alice", managerId: null },
      { id: "carol", managerId: "bob" },
    ]);
    expect(graphBoundary.focusedUserIds.at(-1)).toBeUndefined();
    expect(graphBoundary.initialExpansion.at(-1)).toBe("all");
    expect(graphBoundary.loadReports.at(-1)).toBeUndefined();
    expect(chartPaths(fetchMock)).toEqual(["/api/org-chart/focused-team/team-platform"]);
  });

  it("shows a named empty state for a known team with no users", async () => {
    renderOrgChart((path) => path === "/api/teams/team-platform"
      ? jsonResponse(teamSearchOption)
      : jsonResponse([]), "/org-chart?teamId=team-platform");

    expect(await screen.findByText("No users found in Platform.")).toBeInTheDocument();
    expect(screen.getByRole("combobox", { name: "Team name" })).toHaveValue("Platform");
    expect(screen.queryByRole("region", { name: "Organisation reporting forest" })).toBeNull();
  });

  it("keeps an empty team pending until its name is hydrated", async () => {
    const team = deferredResponse();
    renderOrgChart((path) => path === "/api/teams/team-platform"
      ? team.promise
      : jsonResponse([]), "/org-chart?teamId=team-platform");

    expect(await screen.findByRole("progressbar", { name: "Loading org chart" })).toBeInTheDocument();
    expect(screen.queryByText("No users found.")).toBeNull();
    await act(async () => team.resolve(jsonResponse(teamSearchOption)));
    expect(await screen.findByText("No users found in Platform.")).toBeInTheDocument();
  });

  it("errors a URL containing both focus parameters without requesting a chart", async () => {
    const fetchMock = renderOrgChart(jsonResponse(orgChart), "/org-chart?view=compact&userId=alice&teamId=team-platform");

    expect(await screen.findByRole("alert")).toHaveTextContent(/either a user or a team/i);
    expect(chartPaths(fetchMock)).toEqual([]);
    expect(fetchMock.mock.calls.some(([input]) => requestPath(input).startsWith("/api/teams/"))).toBe(false);
    expect(screen.getByRole("link", { name: "Reset search" })).toHaveAttribute("href", "/org-chart?view=compact");
  });

  it("reports a direct team hydration failure and hides both chart representations", async () => {
    renderOrgChart((path) => path === "/api/teams/team-platform"
      ? jsonResponse({}, 500)
      : jsonResponse(teamForest), "/org-chart?teamId=team-platform");

    expect(await screen.findByRole("alert")).toHaveTextContent(/couldn’t load the focused org chart/i);
    expect(screen.queryByRole("region", { name: "Organisation reporting forest" })).toBeNull();
    expect(screen.queryByRole("list", { name: "Organisation reporting hierarchy" })).toBeNull();
  });

  it("searches for a team and navigates with teamId while preserving unrelated parameters", async () => {
    const fetchMock = renderOrgChart((path) => {
      if (path === "/api/teams/search") return jsonResponse([teamSearchOption]);
      if (path === "/api/teams/team-platform") return jsonResponse(teamSearchOption);
      if (path === "/api/org-chart/focused-team/team-platform") return jsonResponse(teamForest);
      return jsonResponse(orgChart);
    }, "/org-chart?view=compact");
    await screen.findByRole("list", { name: "Organisation reporting hierarchy" });

    fireEvent.click(screen.getByRole("radio", { name: "Team" }));
    await choosePlatform();

    await waitFor(() => expect(screen.getByLabelText("Current URL"))
      .toHaveTextContent("/org-chart?view=compact&teamId=team-platform"));
    expect(await screen.findByRole("list", { name: "Organisation reporting hierarchy" })).toHaveTextContent("Carol Example");
    expect(chartPaths(fetchMock)).toContain("/api/org-chart/focused-team/team-platform");
  });

  it("hydrates a nested focused user without replacing later edits with the loaded display name", async () => {
    renderOrgChart(jsonResponse(orgChart[0]), "/org-chart?userId=child-1");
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
      reports: [{ ...orgChart[0].reports[0], id: userId, reports: [] }],
    };
    const fetchMock = renderOrgChart(jsonResponse(focusedTree), `/org-chart?userId=${userId.toUpperCase()}`);

    await screen.findByRole("list", { name: "Organisation reporting hierarchy" });

    expect(screen.getByRole("combobox")).toHaveValue("Margaret Hamilton");
    expect(screen.queryByRole("button", { name: "Search" })).toBeNull();
    expect(graphBoundary.focusedUserIds).toEqual([userId]);
    expect(chartPaths(fetchMock)).toEqual([`/api/org-chart/focused-user/${userId}`]);
    expect(screen.getByLabelText("Current URL")).toHaveTextContent(`/org-chart?userId=${userId.toUpperCase()}`);
  });

  it.each(["NOT-A-UUID", "", " ABCDEFAB-1234-5678-90AB-ABCDEF123456 ", "ABCDEFAB-1234-5678-90AB-ABCDEF123456\n"])(
    "preserves malformed focused URL input %j for backend validation",
    async (userId) => {
      const fetchMock = renderOrgChart(jsonResponse({}, 400), `/org-chart?userId=${encodeURIComponent(userId)}`);

      expect(await screen.findByRole("alert")).toHaveTextContent(/couldn’t load the focused org chart/i);
      expect(chartPaths(fetchMock)).toEqual([`/api/org-chart/focused-user/${encodeURIComponent(userId)}`]);
      expect(screen.getByRole("link", { name: "Reset search" })).toBeInTheDocument();
      expect(screen.queryByRole("list", { name: "Organisation reporting hierarchy" })).toBeNull();
    },
  );

  it("pushes autocomplete selection into history while preserving other parameters and reloads Back and Forward views", async () => {
    const fetchMock = renderOrgChart((path) => {
      if (path === "/api/users/search") return jsonResponse([searchOption]);
      return jsonResponse(path === "/api/org-chart/default" ? orgChart : orgChart[0]);
    }, "/org-chart?view=compact");
    await screen.findByRole("list", { name: "Organisation reporting hierarchy" });
    expect(screen.getByLabelText("Current URL")).toHaveTextContent("/org-chart?view=compact");
    expect(chartPaths(fetchMock)).toEqual(["/api/org-chart/default"]);
    await chooseMargaret();
    await waitFor(() => expect(graphBoundary.focusedUserIds.at(-1)).toBe("child-1"));
    expect(screen.getByLabelText("Current URL")).toHaveTextContent("/org-chart?view=compact&userId=child-1");
    fireEvent.click(screen.getByRole("button", { name: "Back" }));
    await waitFor(() => expect(chartPaths(fetchMock)).toHaveLength(3));
    await waitFor(() => expect(graphBoundary.focusedUserIds.at(-1)).toBeUndefined());
    expect(screen.getByRole("combobox")).toHaveValue("");
    fireEvent.click(screen.getByRole("button", { name: "Forward" }));
    await waitFor(() => expect(graphBoundary.focusedUserIds.at(-1)).toBe("child-1"));
    expect(screen.getByRole("combobox")).toHaveValue("Margaret Hamilton");
    expect(chartPaths(fetchMock)).toEqual([
      "/api/org-chart/default", "/api/org-chart/focused-user/child-1", "/api/org-chart/default", "/api/org-chart/focused-user/child-1",
    ]);
  });

  it.each(["request", "decoder", "render"])("replaces both focused chart representations on %s failure", async (failure) => {
    const payload = failure === "decoder" ? { broken: true } : orgChart[0];
    renderOrgChart(jsonResponse(payload, failure === "request" ? 500 : 200), "/org-chart?userId=child-1");
    if (failure === "render") {
      fireEvent.click(await screen.findByRole("button", { name: "Simulate graph error" }));
    }
    expect(await screen.findByRole("alert")).toHaveTextContent(/couldn’t load the focused org chart/i);
    expect(screen.getByRole("link", { name: "Reset search" })).toHaveAttribute("href", "/org-chart");
    expect(screen.queryByRole("region", { name: "Organisation reporting forest" })).toBeNull();
    expect(screen.queryByRole("list", { name: "Organisation reporting hierarchy" })).toBeNull();
  });

  it.each(["request", "render"])("retries the same selected user after a focused %s failure", async (failure) => {
    const retry = deferredResponse();
    let focusedRequests = 0;
    const fetchMock = renderOrgChart((path) => {
      if (path === "/api/users/search") return jsonResponse([searchOption]);
      if (path === "/api/org-chart/default") return jsonResponse(orgChart);
      if (++focusedRequests === 1) return jsonResponse(failure === "request" ? {} : orgChart[0], failure === "request" ? 500 : 200);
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

    expect(await screen.findByRole("progressbar", { name: "Loading org chart" })).toBeInTheDocument();
    expect(screen.getByRole("combobox")).toBeDisabled();
    expect(screen.queryByRole("alert")).toBeNull();
    expect(screen.queryByRole("list", { name: "Organisation reporting hierarchy" })).toBeNull();
    await act(async () => retry.resolve(jsonResponse(orgChart[0])));
    expect(await screen.findByRole("list", { name: "Organisation reporting hierarchy" })).toHaveTextContent("Margaret Hamilton");
    expect(screen.getByRole("region", { name: "Organisation reporting forest" })).toBeInTheDocument();
    expect(chartPaths(fetchMock)).toEqual([
      "/api/org-chart/default", "/api/org-chart/focused-user/child-1", "/api/org-chart/focused-user/child-1",
    ]);
    expect(screen.getByLabelText("Current URL")).toHaveTextContent("/org-chart?view=compact&userId=child-1");
  });

  it("retains a locally selected name after failure and Reset loads a fresh full chart with other parameters intact", async () => {
    const freshFull = deferredResponse();
    let fullRequests = 0;
    const fetchMock = renderOrgChart((path) => {
      if (path === "/api/users/search") return jsonResponse([searchOption]);
      if (path === "/api/org-chart/default") return ++fullRequests === 1 ? jsonResponse(orgChart) : freshFull.promise;
      return jsonResponse({}, 500);
    }, "/org-chart?view=compact");
    await screen.findByRole("list", { name: "Organisation reporting hierarchy" });
    await chooseMargaret();
    await screen.findByRole("alert");
    expect(screen.getByRole("combobox")).toHaveValue("Margaret Hamilton");
    fireEvent.click(screen.getByRole("link", { name: "Reset search" }));
    expect(await screen.findByRole("progressbar", { name: "Loading org chart" })).toBeInTheDocument();
    expect(screen.getByLabelText("Current URL")).toHaveTextContent("/org-chart?view=compact");
    expect(screen.getByRole("combobox")).toHaveValue("");
    expect(screen.getByRole("combobox")).toBeDisabled();
    expect(screen.queryByRole("list", { name: "Organisation reporting hierarchy" })).toBeNull();
    expect(chartPaths(fetchMock)).toEqual(["/api/org-chart/default", "/api/org-chart/focused-user/child-1", "/api/org-chart/default"]);
    await act(async () => freshFull.resolve(jsonResponse([orgChart[1]])));
    const hierarchy = await screen.findByRole("list", { name: "Organisation reporting hierarchy" });
    expect(within(hierarchy).getAllByRole("listitem")).toHaveLength(1);
    expect(hierarchy).toHaveTextContent("Dorothy Vaughan");
    fireEvent.click(screen.getByRole("button", { name: "Back" }));
    await screen.findByRole("alert");
    expect(chartPaths(fetchMock).at(-1)).toBe("/api/org-chart/focused-user/child-1");
  });

  it("allows Reset during focused loading and ignores the obsolete focused completion", async () => {
    const focused = deferredResponse();
    const full = deferredResponse();
    const fetchMock = renderOrgChart((path) => path === "/api/org-chart/default" ? full.promise : focused.promise,
      "/org-chart?userId=child-1&view=compact");
    await screen.findByRole("progressbar", { name: "Loading org chart" });
    fireEvent.click(screen.getByRole("link", { name: "Reset search" }));
    await waitFor(() => expect(chartPaths(fetchMock)).toHaveLength(2));
    await act(async () => full.resolve(jsonResponse([orgChart[1]])));
    await screen.findByRole("list", { name: "Organisation reporting hierarchy" });
    await act(async () => focused.resolve(jsonResponse(orgChart[0])));
    expect(screen.getByRole("list", { name: "Organisation reporting hierarchy" })).toHaveTextContent("Dorothy Vaughan");
    expect(screen.queryByText(/Katherine Johnson/)).toBeNull();
    expect(screen.getByRole("combobox")).toHaveValue("");
    expect(graphBoundary.focusedUserIds).toEqual([undefined]);
  });

  it("does not restore a previously loaded full chart when Reset interrupts a pending focus", async () => {
    const focused = deferredResponse();
    const reset = deferredResponse();
    let fullRequests = 0;
    renderOrgChart((path) => {
      if (path === "/api/users/search") return jsonResponse([searchOption]);
      if (path === "/api/org-chart/default") return ++fullRequests === 1 ? jsonResponse(orgChart) : reset.promise;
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
    expect(await screen.findByRole("list", { name: "Organisation reporting hierarchy" })).toHaveTextContent("Dorothy Vaughan");
  });

  it("switches mode during a pending focus, retains its label, and ignores the stale focused completion", async () => {
    const focused = deferredResponse();
    const reset = deferredResponse();
    let fullRequests = 0;
    const fetchMock = renderOrgChart((path) => {
      if (path === "/api/users/search") return jsonResponse([searchOption]);
      if (path === "/api/teams/search") return jsonResponse([]);
      if (path === "/api/org-chart/default") return ++fullRequests === 1 ? jsonResponse(orgChart) : reset.promise;
      return focused.promise;
    }, "/org-chart?view=compact");
    await screen.findByRole("list", { name: "Organisation reporting hierarchy" });
    await chooseMargaret();
    await screen.findByRole("progressbar", { name: "Loading org chart" });

    fireEvent.click(screen.getByRole("radio", { name: "Team" }));

    expect(screen.getByRole("combobox", { name: "Team name" })).toHaveValue("Margaret Hamilton");
    expect(screen.getByLabelText("Current URL")).toHaveTextContent("/org-chart?view=compact");
    await waitFor(() => expect(fetchMock.mock.calls.filter(([input]) => requestPath(input) === "/api/teams/search")).toHaveLength(1));
    expect(fetchMock.mock.calls.filter(([input]) => requestPath(input) === "/api/users/search")).toHaveLength(1);
    await act(async () => reset.resolve(jsonResponse([orgChart[1]])));
    await act(async () => focused.resolve(jsonResponse(orgChart[0])));
    expect(await screen.findByRole("list", { name: "Organisation reporting hierarchy" })).toHaveTextContent("Dorothy Vaughan");
    expect(screen.queryByText(/Katherine Johnson/)).toBeNull();
  });

  it("restores the radio mode across full, user, and team Back/Forward states", async () => {
    renderOrgChart((path) => {
      if (path === "/api/users/search") return jsonResponse([searchOption]);
      if (path === "/api/teams/search") return jsonResponse([teamSearchOption]);
      if (path === "/api/teams/team-platform") return jsonResponse(teamSearchOption);
      if (path === "/api/org-chart/focused-team/team-platform") return jsonResponse(teamForest);
      return jsonResponse(path === "/api/org-chart/default" ? orgChart : orgChart[0]);
    });
    await screen.findByRole("list", { name: "Organisation reporting hierarchy" });
    await chooseMargaret();
    await waitFor(() => expect(screen.getByLabelText("Current URL")).toHaveTextContent("userId=child-1"));
    fireEvent.click(screen.getByRole("radio", { name: "Team" }));
    await waitFor(() => expect(screen.getByLabelText("Current URL")).toHaveTextContent("/org-chart"));
    await choosePlatform();
    await waitFor(() => expect(screen.getByLabelText("Current URL")).toHaveTextContent("teamId=team-platform"));

    fireEvent.click(screen.getByRole("button", { name: "Back" }));
    await waitFor(() => expect(screen.getByRole("radio", { name: "Team" })).toBeChecked());
    fireEvent.click(screen.getByRole("button", { name: "Back" }));
    await waitFor(() => expect(screen.getByRole("radio", { name: "User" })).toBeChecked());
    fireEvent.click(screen.getByRole("button", { name: "Forward" }));
    await waitFor(() => expect(screen.getByRole("radio", { name: "Team" })).toBeChecked());
    fireEvent.click(screen.getByRole("button", { name: "Forward" }));
    await waitFor(() => expect(screen.getByLabelText("Current URL")).toHaveTextContent("teamId=team-platform"));
    expect(screen.getByRole("radio", { name: "Team" })).toBeChecked();
  });

  it("keeps Team mode after an ordinary Reset", async () => {
    renderOrgChart((path) => {
      if (path === "/api/teams/team-platform") return jsonResponse(teamSearchOption);
      if (path === "/api/org-chart/focused-team/team-platform") return jsonResponse(teamForest);
      return jsonResponse(orgChart);
    }, "/org-chart?teamId=team-platform");
    await screen.findByRole("list", { name: "Organisation reporting hierarchy" });

    fireEvent.click(screen.getByRole("link", { name: "Reset search" }));

    await waitFor(() => expect(screen.getByLabelText("Current URL")).toHaveTextContent("/org-chart"));
    expect(screen.getByRole("radio", { name: "Team" })).toBeChecked();
    expect(screen.getByRole("combobox", { name: "Team name" })).toHaveValue("");
  });

  it("retries the same selected team after a focused request failure", async () => {
    let focusedRequests = 0;
    renderOrgChart((path) => {
      if (path === "/api/teams/search") return jsonResponse([teamSearchOption]);
      if (path === "/api/teams/team-platform") return jsonResponse(teamSearchOption);
      if (path === "/api/org-chart/focused-team/team-platform") {
        focusedRequests += 1;
        return focusedRequests === 1 ? jsonResponse({}, 500) : jsonResponse(teamForest);
      }
      return jsonResponse(orgChart);
    }, "/org-chart?teamId=team-platform");
    await screen.findByRole("alert");

    await choosePlatform();

    expect(await screen.findByRole("list", { name: "Organisation reporting hierarchy" })).toHaveTextContent("Carol Example");
    expect(focusedRequests).toBe(2);
  });

  it("retries failed team metadata with the same locally selected team", async () => {
    let teamRequests = 0;
    renderOrgChart((path) => {
      if (path === "/api/teams/search") return jsonResponse([teamSearchOption]);
      if (path === "/api/teams/team-platform") {
        teamRequests += 1;
        return teamRequests === 1 ? jsonResponse({}, 500) : jsonResponse(teamSearchOption);
      }
      if (path === "/api/org-chart/focused-team/team-platform") return jsonResponse(teamForest);
      return jsonResponse(orgChart);
    });
    await screen.findByRole("list", { name: "Organisation reporting hierarchy" });
    fireEvent.click(screen.getByRole("radio", { name: "Team" }));
    await choosePlatform();
    await screen.findByRole("alert");

    await choosePlatform();

    expect(await screen.findByRole("list", { name: "Organisation reporting hierarchy" })).toHaveTextContent("Carol Example");
    expect(teamRequests).toBe(2);
  });
});

const searchOption = {
  id: "child-1", fullName: "Margaret Hamilton", email: "margaret@example.com",
  jobRoleId: "role-lead", jobRoleName: "Engineering Lead",
};

const teamSearchOption = { id: "team-platform", name: "Platform", colour: "#123456" };

const teamForest: UserTreeNode[] = [
  {
    id: "alice", fullName: "Alice Example", email: "alice@example.com", supplierName: null,
    managerId: null, team: teamSearchOption, jobRole: null, roles: ["USER"], reportCount: 0, reports: [],
  },
  {
    id: "carol", fullName: "Carol Example", email: "carol@example.com", supplierName: null,
    managerId: "bob", team: teamSearchOption, jobRole: null, roles: ["USER"], reportCount: 0, reports: [],
  },
];

async function chooseMargaret() {
  fireEvent.change(screen.getByRole("combobox"), { target: { value: "Marg" } });
  fireEvent.click(await screen.findByRole("option", { name: /margaret@example.com/i }));
}

async function choosePlatform() {
  fireEvent.change(screen.getByRole("combobox", { name: "Team name" }), { target: { value: "Pla" } });
  fireEvent.click(await screen.findByRole("option", { name: /Platform.*#123456/i }));
}

function chartPaths(fetchMock: ReturnType<typeof vi.fn>): string[] {
  return fetchMock.mock.calls.map(([input]) => requestPath(input)).filter((path) => path.startsWith("/api/org-chart"));
}

function deferredResponse() {
  let resolve!: (response: Response) => void;
  const promise = new Promise<Response>((resolver) => { resolve = resolver; });
  return { promise, resolve };
}
