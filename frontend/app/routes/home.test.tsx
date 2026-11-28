import { fireEvent, screen, waitFor, within } from "@testing-library/react";
import { MemoryRouter } from "react-router";
import { afterEach, describe, expect, it, vi } from "vitest";

import { AuthBoundary } from "../auth/auth-boundary";
import { SessionProvider } from "../auth/session-context";
import { renderWithTheme } from "../test/render";
import HomeRoute from "./home";

const userSession = {
  authenticated: true,
  profileComplete: true,
  user: {
    id: "d2fd8379-190a-4991-a413-0d3da20a2816",
    fullName: "  Ada   Lovelace  ",
    email: "ada@example.com",
    roles: ["USER"],
  },
};

const adminSession = {
  ...userSession,
  user: { ...userSession.user, roles: ["USER", "ADMIN"] },
};

const health = {
  overview: {
    totalPositions: 18,
    occupiedPositions: 18,
    vacantPositions: 0,
    vacancyRate: 0,
    totalPeople: 18,
    contractorCount: 4,
    totalTeams: 1,
    teamSizes: [
      {
        teamId: "00000000-0000-4000-8000-000000000001",
        teamName: "Platform",
        colour: "#123abc",
        memberCount: 9,
      },
    ],
    structure: {
      managerCount: 5,
      averageManagerSpan: 2.6,
      maximumManagerSpan: 7,
      averageReportingDepth: 1.4,
      maximumReportingDepth: 4,
    },
  },
};

const attention = {
  additionalRootCount: 0,
  rootCandidates: [],
  positionsWithoutTeams: [
    {
      positionId: "00000000-0000-4000-8000-000000000002",
      jobRoleName: "Lead",
      occupantFullName: "Grace Hopper",
      vacant: false,
    },
  ],
  incompleteProfiles: [],
  onePersonTeams: [],
  similarJobRoles: [],
  wideManagerSpans: [],
  vacantManagers: [],
};

function jsonResponse(payload: unknown, status = 200): Response {
  return new Response(JSON.stringify(payload), {
    status,
    headers: { "Content-Type": "application/json" },
  });
}

function requestPath(input: RequestInfo | URL): string {
  if (input instanceof Request) return new URL(input.url).pathname;
  return new URL(input.toString(), window.location.href).pathname;
}

function deferred<T>(): { promise: Promise<T>; resolve: (value: T) => void } {
  let resolve!: (value: T) => void;
  const promise = new Promise<T>((nextResolve) => {
    resolve = nextResolve;
  });
  return { promise, resolve };
}

function renderHome(
  healthResponses: Array<Response | Promise<Response>>,
  session: typeof userSession = userSession,
): ReturnType<typeof vi.fn> {
  let healthIndex = 0;
  const fetchMock = vi.fn((input: RequestInfo | URL) => {
    const path = requestPath(input);
    if (path === "/api/session") return Promise.resolve(jsonResponse(session));
    if (path === "/api/csrf") {
      return Promise.resolve(
        jsonResponse({
          parameterName: "_csrf",
          headerName: "X-XSRF-TOKEN",
          token: "csrf-value",
        }),
      );
    }
    if (path === "/api/organisation-health") {
      const response = healthResponses[Math.min(healthIndex, healthResponses.length - 1)];
      healthIndex += 1;
      return Promise.resolve(response);
    }
    return Promise.resolve(jsonResponse({}, 404));
  });
  vi.stubGlobal("fetch", fetchMock);

  renderWithTheme(
    <SessionProvider>
      <AuthBoundary>
        <MemoryRouter>
          <HomeRoute />
        </MemoryRouter>
      </AuthBoundary>
    </SessionProvider>,
  );
  return fetchMock;
}

describe("HomeRoute", () => {
  afterEach(() => {
    vi.restoreAllMocks();
    vi.unstubAllGlobals();
  });

  it("shows a stable dashboard loading region while health is pending", async () => {
    const pending = deferred<Response>();
    renderHome([pending.promise]);

    expect(
      await screen.findByRole("status", { name: "Loading organisation health" }),
    ).toBeInTheDocument();
    expect(screen.queryByText("What would you like to do?")).toBeNull();

    pending.resolve(jsonResponse(health));
  });

  it("shows the complete overview without administrator-only content to a user", async () => {
    renderHome([jsonResponse(health)]);

    await screen.findByRole("region", { name: "Team sizes" });
    const main = screen.getByRole("main");
    expect(main).toHaveTextContent("Welcome back, Ada");
    expect(main).toHaveTextContent("18People");
    expect(main).toHaveTextContent("1Teams");
    expect(main).toHaveTextContent("4Contractors");
    expect(within(main).getByRole("region", { name: "Organisation structure" })).toHaveTextContent(
      "Average position manager span2.6",
    );
    expect(within(main).queryByText(/needs attention/i)).toBeNull();
    expect(within(main).queryByText("Administration")).toBeNull();
    expect(screen.queryByText("What would you like to do?")).toBeNull();
  });

  it("shows a retryable page error without page-level navigation actions", async () => {
    renderHome([jsonResponse({ code: "ORG_CHART_INVALID" }, 409)]);

    const alert = await screen.findByRole("alert");
    expect(alert).toHaveTextContent("We couldn’t load organisation health");
    expect(screen.getByRole("button", { name: "Try again" })).toBeInTheDocument();
    expect(screen.queryByRole("link", { name: "View org chart" })).toBeNull();
    expect(screen.queryByRole("link", { name: "Edit my profile" })).toBeNull();
    expect(screen.queryByText("ORG_CHART_INVALID")).toBeNull();
  });

  it("retries with a fresh request and replaces the error with the overview", async () => {
    const fetchMock = renderHome([jsonResponse({}, 500), jsonResponse(health)]);
    await screen.findByRole("alert");

    fireEvent.click(screen.getByRole("button", { name: "Try again" }));

    expect(screen.getByRole("status", { name: "Loading organisation health" })).toBeInTheDocument();
    expect(await screen.findByRole("region", { name: "Team sizes" })).toBeInTheDocument();
    await waitFor(() =>
      expect(
        fetchMock.mock.calls.filter(([input]) => requestPath(input) === "/api/organisation-health"),
      ).toHaveLength(2),
    );
  });

  it("puts administrator attention before the overview without home-page management links", async () => {
    renderHome([jsonResponse({ ...health, attention })], adminSession);

    const attentionRegion = await screen.findByRole("region", { name: "Needs attention" });
    const teamRegion = screen.getByRole("region", { name: "Team sizes" });
    expect(
      attentionRegion.compareDocumentPosition(teamRegion) & Node.DOCUMENT_POSITION_FOLLOWING,
    ).toBeTruthy();
    expect(screen.getByText("Platform")).toBeInTheDocument();
    expect(screen.queryByRole("region", { name: "Administration" })).toBeNull();
    expect(screen.queryByRole("link", { name: "Manage people" })).toBeNull();
    expect(screen.queryByRole("link", { name: "Manage teams" })).toBeNull();
    expect(screen.queryByRole("link", { name: "Manage job roles" })).toBeNull();
    expect(screen.queryByRole("link", { name: "Organisation data" })).toBeNull();
    expect(screen.queryByRole("link", { name: "View org chart" })).toBeNull();
    expect(screen.queryByRole("link", { name: "Edit my profile" })).toBeNull();
  });

  it("renders server-supplied totals and attention classifications even when they disagree", async () => {
    renderHome(
      [
        jsonResponse({
          overview: {
            ...health.overview,
            vacantPositions: 3,
            totalTeams: 20,
            structure: { ...health.overview.structure, averageManagerSpan: 8 },
          },
          attention: {
            ...attention,
            additionalRootCount: 4,
            wideManagerSpans: [{ ...attention.positionsWithoutTeams[0], directReportCount: 10 }],
            vacantManagers: [{ ...attention.positionsWithoutTeams[0], directReportCount: 2 }],
          },
          futureMetric: true,
        }),
      ],
      adminSession,
    );

    const attentionRegion = await screen.findByRole("region", { name: "Needs attention" });
    expect(
      within(attentionRegion).getByRole("heading", { name: "Wide manager spans" }),
    ).toBeInTheDocument();
    expect(
      within(attentionRegion).getByRole("link", {
        name: "Edit Lead — Grace Hopper position (10 direct-report positions)",
      }),
    ).toBeInTheDocument();
    expect(
      within(attentionRegion).getByRole("heading", { name: "Vacant management positions" }),
    ).toBeInTheDocument();
    expect(attentionRegion).toHaveTextContent("4 additional roots");
    expect(screen.getByRole("main")).toHaveTextContent("20Teams");
    expect(screen.getByRole("region", { name: "Organisation structure" })).toHaveTextContent(
      "Average position manager span8",
    );
    expect(screen.queryByRole("alert")).toBeNull();
  });

  it("offers import and create routes when an administrator organisation is empty", async () => {
    const emptyHealth = {
      overview: {
        totalPositions: 0,
        occupiedPositions: 0,
        vacantPositions: 0,
        vacancyRate: 0,
        totalPeople: 0,
        contractorCount: 0,
        totalTeams: 0,
        teamSizes: [],
        structure: {
          managerCount: 0,
          averageManagerSpan: 0,
          maximumManagerSpan: 0,
          averageReportingDepth: 0,
          maximumReportingDepth: 0,
        },
      },
      attention: {
        additionalRootCount: 0,
        rootCandidates: [],
        positionsWithoutTeams: [],
        incompleteProfiles: [],
        onePersonTeams: [],
        similarJobRoles: [],
        wideManagerSpans: [],
        vacantManagers: [],
      },
    };
    renderHome([jsonResponse(emptyHealth)], adminSession);

    expect(await screen.findByRole("link", { name: "Import people" })).toHaveAttribute(
      "href",
      "/organisation-data/csv",
    );
    expect(screen.getByRole("link", { name: "Create a position" })).toHaveAttribute(
      "href",
      "/positions",
    );
  });

  it("shows an all-vacant hierarchy without the empty-organisation setup prompt", async () => {
    const vacantHealth = {
      overview: {
        totalPositions: 3,
        occupiedPositions: 0,
        vacantPositions: 3,
        vacancyRate: 100,
        totalPeople: 0,
        contractorCount: 0,
        totalTeams: 0,
        teamSizes: [],
        structure: {
          managerCount: 1,
          averageManagerSpan: 2,
          maximumManagerSpan: 2,
          averageReportingDepth: 0.7,
          maximumReportingDepth: 1,
        },
      },
      attention: {
        additionalRootCount: 0,
        rootCandidates: [],
        positionsWithoutTeams: [],
        incompleteProfiles: [],
        onePersonTeams: [],
        similarJobRoles: [],
        wideManagerSpans: [],
        vacantManagers: [
          {
            positionId: "00000000-0000-4000-8000-000000000009",
            jobRoleName: "Director",
            occupantFullName: null,
            vacant: true,
            directReportCount: 2,
          },
        ],
      },
    };
    renderHome([jsonResponse(vacantHealth)], adminSession);

    expect(
      await screen.findByRole("link", {
        name: "Edit Director — Vacant position (2 direct-report positions)",
      }),
    ).toHaveAttribute("href", "/positions?editPositionId=00000000-0000-4000-8000-000000000009");
    expect(screen.queryByRole("heading", { name: "Add your first people" })).toBeNull();
    expect(screen.queryByText("Your organisation is ready to grow")).toBeNull();
    expect(screen.getByText("Vacancy rate").parentElement).toHaveTextContent("100%");
  });

  it("treats missing attention in an administrator response as a retryable error", async () => {
    renderHome([jsonResponse(health)], adminSession);

    expect(await screen.findByRole("alert")).toHaveTextContent(
      "We couldn’t load organisation health",
    );
    expect(screen.queryByRole("region", { name: "Team sizes" })).toBeNull();
    expect(screen.getByRole("button", { name: "Try again" })).toBeInTheDocument();
  });

  it("never renders attention for a user even if a response unexpectedly contains it", async () => {
    renderHome([jsonResponse({ ...health, attention })]);

    expect(await screen.findByRole("region", { name: "Team sizes" })).toBeInTheDocument();
    expect(screen.queryByRole("region", { name: "Needs attention" })).toBeNull();
    expect(screen.queryByRole("region", { name: "Administration" })).toBeNull();
  });
});
