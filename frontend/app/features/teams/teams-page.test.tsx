import { fireEvent, screen, waitFor, within } from "@testing-library/react";
import { MemoryRouter } from "react-router";
import { afterEach, describe, expect, it, vi } from "vitest";

import { AuthBoundary } from "../../auth/auth-boundary";
import { SessionProvider } from "../../auth/session-context";
import { renderWithTheme } from "../../test/render";
import { TeamsPage } from "./teams-page";

const authenticatedSession = {
  authenticated: true as const,
  profileComplete: true,
  user: {
    id: "018f09e0-7c21-7a12-9c4e-1f41d80e1480",
    fullName: "Admin User",
    email: "admin@example.com",
    roles: ["USER", "ADMIN"],
  },
};

const teams = [
  {
    id: "018f09e0-7c21-7a12-9c4e-1f41d80e1482",
    name: "Platform",
    colour: "#123456",
    teamSize: 0,
  },
  {
    id: "018f09e0-7c21-7a12-9c4e-1f41d80e1481",
    name: "Analytics",
    colour: "#ffffff",
    teamSize: 2,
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

function renderTeams(teamResponse: Response | Promise<Response>): void {
  renderTeamsWithFetch(
    vi.fn((input: RequestInfo | URL) => {
      const path = requestPath(input);
      if (path === "/api/session") {
        return Promise.resolve(jsonResponse(authenticatedSession));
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
      return Promise.resolve(teamResponse);
    }),
  );
}

function renderTeamsWithFetch(fetchMock: ReturnType<typeof vi.fn>): void {
  vi.stubGlobal("fetch", fetchMock);

  renderWithTheme(
    <SessionProvider>
      <AuthBoundary>
        <MemoryRouter>
          <TeamsPage />
        </MemoryRouter>
      </AuthBoundary>
    </SessionProvider>,
  );
}

describe("TeamsPage", () => {
  afterEach(() => {
    vi.restoreAllMocks();
    vi.unstubAllGlobals();
  });

  it("lists teams sorted by name with an edit action", async () => {
    renderTeams(jsonResponse(teams));

    expect(
      await screen.findByRole("heading", { level: 1, name: "Manage teams" }),
    ).toBeInTheDocument();
    await screen.findByText("Platform");
    const rows = screen.getAllByRole("row").slice(1);
    expect(rows.map((row) => within(row).getAllByRole("cell")[0].textContent)).toEqual([
      "Analytics",
      "Platform",
    ]);
    expect(screen.getByRole("link", { name: "Back to home" })).toHaveAttribute("href", "/");
    expect(screen.getAllByRole("button", { name: /edit/i })).toHaveLength(2);
    expect(screen.getAllByRole("button", { name: /delete/i })).toHaveLength(2);
    for (const row of rows) {
      expect(
        within(row)
          .getAllByRole("button")
          .map((button) => button.getAttribute("aria-label")),
      ).toEqual([
        `Edit ${within(row).getAllByRole("cell")[0].textContent}`,
        `Delete ${within(row).getAllByRole("cell")[0].textContent}`,
      ]);
    }
    expect(screen.getByRole("button", { name: "Delete Analytics" })).toBeDisabled();
    expect(screen.getByRole("button", { name: "Delete Platform" })).toBeEnabled();
    expect(screen.getByRole("img", { name: "Analytics colour: #ffffff" })).toHaveStyle({
      backgroundColor: "#ffffff",
      borderStyle: "solid",
    });
    expect(screen.getByRole("img", { name: "Platform colour: #123456" })).toHaveStyle({
      backgroundColor: "#123456",
    });
  });

  it("explains direct-assignment blockers with plural tooltip copy", async () => {
    renderTeams(jsonResponse(teams));

    const analyticsDelete = await screen.findByRole("button", { name: "Delete Analytics" });
    const tooltipTarget = analyticsDelete.parentElement!;
    fireEvent.keyDown(document, { key: "Tab" });
    tooltipTarget.focus();
    expect(await screen.findByRole("tooltip")).toHaveTextContent(
      "This team has 2 members. Reassign them before deleting the team.",
    );
    expect(tooltipTarget).toHaveAccessibleDescription(
      "This team has 2 members. Reassign them before deleting the team.",
    );
  });

  it("uses singular member copy for a one-person team", async () => {
    renderTeams(jsonResponse([{ ...teams[0], teamSize: 1 }]));

    const platformDelete = await screen.findByRole("button", { name: "Delete Platform" });
    fireEvent.mouseOver(platformDelete.parentElement!);
    expect(
      await screen.findByText("This team has 1 member. Reassign them before deleting the team."),
    ).toBeInTheDocument();
  });

  it("opens confirmation for an unused team and cancellation issues no delete", async () => {
    const fetchMock = vi.fn((input: RequestInfo | URL, init?: RequestInit) => {
      const path = requestPath(input);
      const method = input instanceof Request ? input.method : (init?.method ?? "GET");
      if (path === "/api/session") return Promise.resolve(jsonResponse(authenticatedSession));
      if (path === "/api/csrf") {
        return Promise.resolve(
          jsonResponse({
            parameterName: "_csrf",
            headerName: "X-XSRF-TOKEN",
            token: "csrf-value",
          }),
        );
      }
      if (method === "DELETE") return Promise.resolve(new Response(null, { status: 204 }));
      return Promise.resolve(jsonResponse(teams));
    });
    renderTeamsWithFetch(fetchMock);

    fireEvent.click(await screen.findByRole("button", { name: "Delete Platform" }));
    expect(screen.getByRole("dialog", { name: "Delete team" })).toHaveTextContent(
      "Delete Platform? This action cannot be undone.",
    );
    fireEvent.click(screen.getByRole("button", { name: "Cancel" }));

    expect(screen.queryByRole("dialog", { name: "Delete team" })).toBeNull();
    expect(
      fetchMock.mock.calls.some(([input, init]) => {
        const method = input instanceof Request ? input.method : init?.method;
        return method === "DELETE";
      }),
    ).toBe(false);
  });

  it("removes an unused team after confirmed deletion", async () => {
    const fetchMock = vi.fn((input: RequestInfo | URL, init?: RequestInit) => {
      const path = requestPath(input);
      if (path === "/api/session") return Promise.resolve(jsonResponse(authenticatedSession));
      if (path === "/api/csrf") {
        return Promise.resolve(
          jsonResponse({
            parameterName: "_csrf",
            headerName: "X-XSRF-TOKEN",
            token: "csrf-value",
          }),
        );
      }
      const request = input instanceof Request ? input : new Request(input, init);
      if (request.method === "DELETE") {
        expect(path).toBe(`/api/teams/${teams[0].id}`);
        expect(request.headers.get("X-XSRF-TOKEN")).toBe("csrf-value");
        return Promise.resolve(new Response(null, { status: 204 }));
      }
      return Promise.resolve(jsonResponse(teams));
    });
    renderTeamsWithFetch(fetchMock);

    fireEvent.click(await screen.findByRole("button", { name: "Delete Platform" }));
    fireEvent.click(screen.getByRole("button", { name: "Delete" }));

    await waitFor(() => expect(screen.queryByText("Platform")).toBeNull());
    expect(screen.queryByRole("dialog", { name: "Delete team" })).toBeNull();
    expect(screen.getByText("Analytics")).toBeInTheDocument();
  });

  it.each([
    [
      409,
      { code: "TEAM_IN_USE", status: 409, message: "In use", path: "/api/teams" },
      "Reassign users from this team before deleting it.",
    ],
    [500, { message: "Database detail" }, "We couldn’t delete this team. Please try again."],
  ])(
    "retains the team and confirmation after a %s delete failure",
    async (status, body, message) => {
      const fetchMock = vi.fn((input: RequestInfo | URL, init?: RequestInit) => {
        const path = requestPath(input);
        if (path === "/api/session") return Promise.resolve(jsonResponse(authenticatedSession));
        if (path === "/api/csrf") {
          return Promise.resolve(
            jsonResponse({
              parameterName: "_csrf",
              headerName: "X-XSRF-TOKEN",
              token: "csrf-value",
            }),
          );
        }
        const method = input instanceof Request ? input.method : init?.method;
        if (method === "DELETE") return Promise.resolve(jsonResponse(body, status));
        return Promise.resolve(jsonResponse(teams));
      });
      renderTeamsWithFetch(fetchMock);

      fireEvent.click(await screen.findByRole("button", { name: "Delete Platform" }));
      fireEvent.click(screen.getByRole("button", { name: "Delete" }));

      expect(await screen.findByRole("alert")).toHaveTextContent(message);
      expect(screen.getByRole("dialog", { name: "Delete team" })).toBeInTheDocument();
      expect(screen.getByText("Platform")).toBeInTheDocument();
      expect(screen.queryByText("Database detail")).toBeNull();
    },
  );

  it("shows the loading state while the team request is pending", async () => {
    renderTeams(new Promise<Response>(() => undefined));

    expect(await screen.findByRole("progressbar", { name: "Loading teams" })).toBeInTheDocument();
    expect(screen.queryByRole("table")).toBeNull();
  });

  it("does not load or display the page for a user without the admin role", async () => {
    const fetchMock = vi.fn((input: RequestInfo | URL) => {
      const path = requestPath(input);
      if (path === "/api/session") {
        return Promise.resolve(
          jsonResponse({
            authenticated: true,
            profileComplete: true,
            user: { ...authenticatedSession.user, roles: ["USER"] },
          }),
        );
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
      return Promise.resolve(jsonResponse(teams));
    });
    renderTeamsWithFetch(fetchMock);

    expect(await screen.findByRole("heading", { name: "Access denied" })).toBeInTheDocument();
    expect(screen.queryByRole("heading", { name: "Manage teams" })).toBeNull();
    expect(fetchMock.mock.calls.some(([input]) => requestPath(input) === "/api/teams")).toBe(false);
  });

  it("shows an empty state when there are no teams", async () => {
    renderTeams(jsonResponse([]));

    expect(await screen.findByText("No teams found.")).toBeInTheDocument();
    expect(screen.queryByRole("table")).toBeNull();
  });

  it("shows a safe error when teams cannot be loaded", async () => {
    renderTeams(jsonResponse({ message: "Database detail" }, 500));

    expect(await screen.findByRole("alert")).toHaveTextContent(
      "We couldn’t load teams. Please try again.",
    );
    expect(screen.queryByText("Database detail")).toBeNull();
    expect(screen.queryByRole("progressbar", { name: "Loading teams" })).toBeNull();
  });

  it("rejects a malformed team list", async () => {
    renderTeams(jsonResponse([{ ...teams[0], colour: "blue" }]));

    expect(await screen.findByRole("alert")).toHaveTextContent(
      "We couldn’t load teams. Please try again.",
    );
    expect(screen.queryByRole("table")).toBeNull();
  });

  it("opens an edit dialog populated with the selected team", async () => {
    renderTeams(jsonResponse(teams));

    fireEvent.click(await screen.findByRole("button", { name: "Edit Analytics" }));

    expect(screen.getByRole("dialog", { name: "Edit team" })).toBeInTheDocument();
    expect(screen.getByRole("textbox", { name: "Name" })).toHaveValue("Analytics");
    expect(screen.getByLabelText("Colour picker")).toHaveValue("#ffffff");
    expect(screen.getByRole("textbox", { name: "Hex colour" })).toHaveValue("#ffffff");
  });

  it("creates a team from the shared team dialog and adds it to the sorted table", async () => {
    const createdTeam = {
      id: "018f09e0-7c21-7a12-9c4e-1f41d80e1483",
      name: "Customer Success",
      colour: "#abcdef",
    };
    const fetchMock = vi.fn((input: RequestInfo | URL, init?: RequestInit) => {
      const path = requestPath(input);
      if (path === "/api/session") return Promise.resolve(jsonResponse(authenticatedSession));
      if (path === "/api/csrf") {
        return Promise.resolve(
          jsonResponse({
            parameterName: "_csrf",
            headerName: "X-XSRF-TOKEN",
            token: "csrf-value",
          }),
        );
      }
      if (
        path === "/api/teams" &&
        (input instanceof Request ? input.method : init?.method) === "POST"
      ) {
        const request = input instanceof Request ? input : new Request(input, init);
        expect(request.headers.get("X-XSRF-TOKEN")).toBe("csrf-value");
        return request.json().then((body) => {
          expect(body).toEqual({ name: "Customer Success", colour: "#ABCDEF" });
          return jsonResponse(createdTeam, 201);
        });
      }
      return Promise.resolve(jsonResponse(teams));
    });
    renderTeamsWithFetch(fetchMock);

    fireEvent.click(await screen.findByRole("button", { name: "Create team" }));

    expect(screen.getByRole("dialog", { name: "Create team" })).toBeInTheDocument();
    expect(screen.getByRole("textbox", { name: "Name" })).toHaveValue("");
    expect(screen.getByLabelText("Colour picker")).toHaveValue("#ffffff");
    expect(screen.getByRole("textbox", { name: "Hex colour" })).toHaveValue("#ffffff");
    fireEvent.change(screen.getByRole("textbox", { name: "Name" }), {
      target: { value: "Customer Success" },
    });
    fireEvent.change(screen.getByRole("textbox", { name: "Hex colour" }), {
      target: { value: "#ABCDEF" },
    });
    expect(screen.getByLabelText("Colour picker")).toHaveValue("#abcdef");
    fireEvent.click(screen.getByRole("button", { name: "Create" }));

    const rows = await screen.findAllByRole("row");
    expect(rows.slice(1).map((row) => within(row).getAllByRole("cell")[0].textContent)).toEqual([
      "Analytics",
      "Customer Success",
      "Platform",
    ]);
    await waitFor(() => expect(screen.queryByRole("dialog", { name: "Create team" })).toBeNull());
  });

  it("saves an edited team name and refreshes the table row", async () => {
    const fetchMock = vi.fn((input: RequestInfo | URL, init?: RequestInit) => {
      const path = requestPath(input);
      if (path === "/api/session") return Promise.resolve(jsonResponse(authenticatedSession));
      if (path === "/api/csrf") {
        return Promise.resolve(
          jsonResponse({
            parameterName: "_csrf",
            headerName: "X-XSRF-TOKEN",
            token: "csrf-value",
          }),
        );
      }
      if (path === `/api/teams/${teams[0].id}`) {
        const request = input instanceof Request ? input : new Request(input, init);
        expect(request.method).toBe("PUT");
        expect(request.headers.get("X-XSRF-TOKEN")).toBe("csrf-value");
        return request.json().then((body) => {
          expect(body).toEqual({ name: "Core Platform", colour: "#654321" });
          return jsonResponse({ ...teams[0], name: "Core Platform", colour: "#654321" });
        });
      }
      return Promise.resolve(jsonResponse(teams));
    });
    renderTeamsWithFetch(fetchMock);
    fireEvent.click(await screen.findByRole("button", { name: "Edit Platform" }));

    fireEvent.change(screen.getByRole("textbox", { name: "Name" }), {
      target: { value: "Core Platform" },
    });
    fireEvent.change(screen.getByLabelText("Colour picker"), {
      target: { value: "#654321" },
    });
    expect(screen.getByRole("textbox", { name: "Hex colour" })).toHaveValue("#654321");
    fireEvent.click(screen.getByRole("button", { name: "Save changes" }));

    expect(await screen.findByText("Core Platform")).toBeInTheDocument();
    await waitFor(() => expect(screen.queryByRole("dialog", { name: "Edit team" })).toBeNull());
  });

  it("retains an invalid raw colour and disables save until it becomes valid", async () => {
    renderTeams(jsonResponse(teams));
    fireEvent.click(await screen.findByRole("button", { name: "Create team" }));

    fireEvent.change(screen.getByRole("textbox", { name: "Name" }), {
      target: { value: "Operations" },
    });
    fireEvent.change(screen.getByRole("textbox", { name: "Hex colour" }), {
      target: { value: "#12" },
    });

    expect(screen.getByRole("textbox", { name: "Hex colour" })).toHaveValue("#12");
    expect(screen.getByLabelText("Colour picker")).toHaveValue("#ffffff");
    expect(screen.getByText("Enter a colour in #RRGGBB format.")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Create" })).toBeDisabled();

    fireEvent.change(screen.getByRole("textbox", { name: "Hex colour" }), {
      target: { value: "#12ABef" },
    });

    expect(screen.getByRole("textbox", { name: "Hex colour" })).toHaveValue("#12ABef");
    expect(screen.getByLabelText("Colour picker")).toHaveValue("#12abef");
    expect(screen.queryByText("Enter a colour in #RRGGBB format.")).toBeNull();
    expect(screen.getByRole("button", { name: "Create" })).toBeEnabled();
  });

  it("keeps the dialog open and reports a safe error when saving fails", async () => {
    const fetchMock = vi.fn((input: RequestInfo | URL) => {
      const path = requestPath(input);
      if (path === "/api/session") return Promise.resolve(jsonResponse(authenticatedSession));
      if (path === "/api/csrf") {
        return Promise.resolve(
          jsonResponse({
            parameterName: "_csrf",
            headerName: "X-XSRF-TOKEN",
            token: "csrf-value",
          }),
        );
      }
      if (path.startsWith("/api/teams/")) {
        return Promise.resolve(jsonResponse({ message: "Database detail" }, 500));
      }
      return Promise.resolve(jsonResponse(teams));
    });
    renderTeamsWithFetch(fetchMock);
    fireEvent.click(await screen.findByRole("button", { name: "Edit Analytics" }));

    fireEvent.click(screen.getByRole("button", { name: "Save changes" }));

    expect(await screen.findByRole("alert")).toHaveTextContent(
      "We couldn’t save this team. Please try again.",
    );
    expect(screen.getByRole("dialog", { name: "Edit team" })).toBeInTheDocument();
    expect(screen.queryByText("Database detail")).toBeNull();
    await waitFor(() => expect(screen.getByRole("button", { name: "Save changes" })).toBeEnabled());
  });
});
