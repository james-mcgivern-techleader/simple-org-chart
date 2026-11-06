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

const health = {
  overview: {
    totalPeople: 18,
    contractorCount: 4,
    totalTeams: 1,
    teamSizes: [{
      teamId: "00000000-0000-4000-8000-000000000001",
      teamName: "Platform",
      colour: "#123abc",
      memberCount: 9,
    }],
    structure: {
      managerCount: 5,
      averageManagerSpan: 2.6,
      maximumManagerSpan: 7,
      averageReportingDepth: 1.4,
      maximumReportingDepth: 4,
    },
  },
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
  const promise = new Promise<T>((nextResolve) => { resolve = nextResolve; });
  return { promise, resolve };
}

function renderHome(healthResponses: Array<Response | Promise<Response>>): ReturnType<typeof vi.fn> {
  let healthIndex = 0;
  const fetchMock = vi.fn((input: RequestInfo | URL) => {
    const path = requestPath(input);
    if (path === "/api/session") return Promise.resolve(jsonResponse(userSession));
    if (path === "/api/csrf") {
      return Promise.resolve(jsonResponse({
        parameterName: "_csrf",
        headerName: "X-XSRF-TOKEN",
        token: "csrf-value",
      }));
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

    expect(await screen.findByRole("heading", { level: 1, name: "Organisation health" }))
      .toBeInTheDocument();
    expect(screen.getByRole("status", { name: "Loading organisation health" })).toBeInTheDocument();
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
    expect(within(main).getByRole("region", { name: "Organisation structure" }))
      .toHaveTextContent("Average manager span2.6");
    expect(within(main).queryByText(/needs attention/i)).toBeNull();
    expect(within(main).queryByText("Administration")).toBeNull();
    expect(screen.queryByText("What would you like to do?")).toBeNull();
  });

  it("shows a retryable page error while preserving chart and profile navigation", async () => {
    renderHome([jsonResponse({ code: "ORG_CHART_INVALID" }, 409)]);

    const alert = await screen.findByRole("alert");
    expect(alert).toHaveTextContent("We couldn’t load organisation health");
    expect(screen.getByRole("button", { name: "Try again" })).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "View org chart" })).toHaveAttribute("href", "/org-chart");
    expect(screen.getByRole("link", { name: "Edit my profile" })).toHaveAttribute("href", "/profile");
    expect(screen.queryByText("ORG_CHART_INVALID")).toBeNull();
  });

  it("retries with a fresh request and replaces the error with the overview", async () => {
    const fetchMock = renderHome([jsonResponse({}, 500), jsonResponse(health)]);
    await screen.findByRole("alert");

    fireEvent.click(screen.getByRole("button", { name: "Try again" }));

    expect(screen.getByRole("status", { name: "Loading organisation health" })).toBeInTheDocument();
    expect(await screen.findByRole("region", { name: "Team sizes" })).toBeInTheDocument();
    await waitFor(() => expect(
      fetchMock.mock.calls.filter(([input]) => requestPath(input) === "/api/organisation-health"),
    ).toHaveLength(2));
  });
});
