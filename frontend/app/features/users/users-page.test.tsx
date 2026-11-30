import { fireEvent, screen, waitFor, within } from "@testing-library/react";
import { MemoryRouter } from "react-router";
import { afterEach, describe, expect, it, vi } from "vitest";

import { AuthBoundary } from "../../auth/auth-boundary";
import { SessionProvider } from "../../auth/session-context";
import { renderWithTheme } from "../../test/render";
import type { Position } from "../positions/model";
import type { User } from "./model";
import { UsersPage } from "./users-page";

const ids = {
  user: "018f09e0-7c21-7a12-9c4e-1f41d80e147b",
  oldPosition: "018f09e0-7c21-7a12-9c4e-1f41d80e147c",
  newPosition: "018f09e0-7c21-7a12-9c4e-1f41d80e147d",
  managerPosition: "018f09e0-7c21-7a12-9c4e-1f41d80e147e",
  role: "018f09e0-7c21-7a12-9c4e-1f41d80e147f",
  newRole: "028f09e0-7c21-7a12-9c4e-1f41d80e147f",
  team: "038f09e0-7c21-7a12-9c4e-1f41d80e147f",
} as const;
const session = {
  authenticated: true,
  profileComplete: true,
  user: {
    id: "048f09e0-7c21-7a12-9c4e-1f41d80e147f",
    fullName: "Admin User",
    email: "admin@example.com",
    roles: ["USER", "ADMIN"],
  },
};
const user: User = {
  id: ids.user,
  fullName: "Ada Lovelace",
  email: "ada@example.com",
  positionId: ids.oldPosition,
  supplierName: null,
  roles: ["USER", "ADMIN"],
};
const positions: Position[] = [
  {
    id: ids.oldPosition,
    managerPositionId: ids.managerPosition,
    teamId: ids.team,
    jobRoleId: ids.role,
    occupant: { id: user.id, fullName: user.fullName, email: user.email },
  },
  {
    id: ids.newPosition,
    managerPositionId: ids.managerPosition,
    teamId: ids.team,
    jobRoleId: ids.newRole,
    occupant: null,
  },
  {
    id: ids.managerPosition,
    managerPositionId: null,
    teamId: null,
    jobRoleId: ids.newRole,
    occupant: { id: ids.managerPosition, fullName: "Grace Hopper", email: "grace@example.com" },
  },
];
const roles = [
  { id: ids.role, name: "Engineer" },
  { id: ids.newRole, name: "Director" },
];
const teams = [{ id: ids.team, name: "Platform", colour: "#123456", teamSize: 1 }];

function positionOptions(source: Position[] = positions) {
  const roleNames = new Map<string, string>(roles.map((role) => [role.id, role.name]));
  const teamNames = new Map<string, string>(teams.map((team) => [team.id, team.name]));
  return source.map((position) => ({
    id: position.id,
    fullName: position.occupant?.fullName ?? null,
    jobRole: roleNames.get(position.jobRoleId)!,
    team: position.teamId === null ? null : teamNames.get(position.teamId)!,
  }));
}

function json(payload: unknown, status = 200): Response {
  return new Response(JSON.stringify(payload), {
    status,
    headers: { "Content-Type": "application/json" },
  });
}

function path(input: RequestInfo | URL): string {
  return new URL(input instanceof Request ? input.url : input.toString(), window.location.href)
    .pathname;
}

function page(users: User[]) {
  return {
    users,
    page: 0,
    size: 25,
    totalElements: users.length,
    totalPages: users.length ? 1 : 0,
  };
}

function renderPage(fetchMock: ReturnType<typeof vi.fn>) {
  vi.stubGlobal("fetch", fetchMock);
  renderWithTheme(
    <SessionProvider>
      <AuthBoundary>
        <MemoryRouter initialEntries={["/users"]}>
          <UsersPage />
        </MemoryRouter>
      </AuthBoundary>
    </SessionProvider>,
  );
}

describe("UsersPage position occupancy", () => {
  afterEach(() => {
    vi.restoreAllMocks();
    vi.unstubAllGlobals();
  });

  it("does not expose complete People profiles to ordinary users", async () => {
    const fetchMock = vi.fn(async (input: RequestInfo | URL) => {
      if (path(input) === "/api/session")
        return json({
          ...session,
          user: { ...session.user, roles: ["USER"] },
        });
      if (path(input) === "/api/csrf")
        return json({ parameterName: "_csrf", headerName: "X-XSRF-TOKEN", token: "csrf" });
      return json({}, 404);
    });
    renderPage(fetchMock);

    expect(await screen.findByRole("heading", { name: "Access denied" })).toBeVisible();
    expect(fetchMock.mock.calls.some(([input]) => path(input).startsWith("/api/users"))).toBe(
      false,
    );
  });

  it("resolves the People table through position, role, team, and manager catalogues", async () => {
    renderPage(
      vi.fn(async (input: RequestInfo | URL) => {
        switch (path(input)) {
          case "/api/session":
            return json(session);
          case "/api/csrf":
            return json({ parameterName: "_csrf", headerName: "X-XSRF-TOKEN", token: "csrf" });
          case "/api/users":
            return json(page([user]));
          case "/api/positions":
            return json(positions);
          case "/api/position-options":
            return json(positionOptions());
          case "/api/job-roles":
            return json(roles);
          case "/api/teams":
            return json(teams);
          default:
            return json({}, 404);
        }
      }),
    );

    const row = await screen.findByRole("row", { name: /Ada Lovelace/ });
    expect(screen.getByRole("link", { name: "Manage directory fields" })).toHaveAttribute(
      "href",
      "/directory-fields",
    );
    expect(row).toHaveTextContent(ids.oldPosition);
    expect(row).toHaveTextContent("Engineer");
    expect(row).toHaveTextContent("Platform");
    expect(row).toHaveTextContent("Grace Hopper — Director");
  });

  it("surfaces a failure from the administrator position catalogue", async () => {
    renderPage(
      vi.fn(async (input: RequestInfo | URL) => {
        switch (path(input)) {
          case "/api/session":
            return json(session);
          case "/api/csrf":
            return json({ parameterName: "_csrf", headerName: "X-XSRF-TOKEN", token: "csrf" });
          case "/api/users":
            return json(page([user]));
          case "/api/positions":
            return json({}, 500);
          case "/api/position-options":
            return json(positionOptions());
          case "/api/job-roles":
            return json(roles);
          case "/api/teams":
            return json(teams);
          default:
            return json({}, 404);
        }
      }),
    );

    expect(await screen.findByRole("alert")).toHaveTextContent("couldn’t load positions");
  });

  it("selects full-name and email sorting and reverses the active direction", async () => {
    const userQueries: URLSearchParams[] = [];
    renderPage(
      vi.fn(async (input: RequestInfo | URL) => {
        const requestUrl = new URL(
          input instanceof Request ? input.url : input.toString(),
          window.location.href,
        );
        switch (requestUrl.pathname) {
          case "/api/session":
            return json(session);
          case "/api/csrf":
            return json({ parameterName: "_csrf", headerName: "X-XSRF-TOKEN", token: "csrf" });
          case "/api/users":
            userQueries.push(new URLSearchParams(requestUrl.search));
            return json(page([user]));
          case "/api/positions":
            return json(positions);
          case "/api/position-options":
            return json(positionOptions());
          case "/api/job-roles":
            return json(roles);
          case "/api/teams":
            return json(teams);
          default:
            return json({}, 404);
        }
      }),
    );

    await screen.findByRole("row", { name: /Ada Lovelace/ });
    expect(userQueries.at(-1)?.get("sort")).toBe("fullName");
    expect(userQueries.at(-1)?.get("direction")).toBe("asc");

    fireEvent.click(screen.getByRole("button", { name: /Full name/ }));
    await waitFor(() => expect(userQueries.at(-1)?.get("direction")).toBe("desc"));
    expect(userQueries.at(-1)?.get("sort")).toBe("fullName");

    fireEvent.click(screen.getByRole("button", { name: /Email/ }));
    await waitFor(() => expect(userQueries.at(-1)?.get("sort")).toBe("email"));
    expect(userQueries.at(-1)?.get("direction")).toBe("asc");

    fireEvent.click(screen.getByRole("button", { name: /Email/ }));
    await waitFor(() => expect(userQueries.at(-1)?.get("direction")).toBe("desc"));
  });

  it("moves a person only after confirmation and pessimistically reloads occupancy", async () => {
    let storedUser = user;
    let storedPositions = positions;
    let positionReads = 0;
    const fetchMock = vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
      const requestPath = path(input);
      const method = input instanceof Request ? input.method : (init?.method ?? "GET");
      if (requestPath === "/api/session") return json(session);
      if (requestPath === "/api/csrf")
        return json({ parameterName: "_csrf", headerName: "X-XSRF-TOKEN", token: "csrf" });
      if (requestPath === "/api/job-roles") return json(roles);
      if (requestPath === "/api/teams") return json(teams);
      if (requestPath === "/api/positions") {
        positionReads++;
        return json(storedPositions);
      }
      if (requestPath === "/api/position-options") return json(positionOptions(storedPositions));
      if (requestPath === "/api/users" && method === "GET") return json(page([storedUser]));
      if (requestPath === `/api/users/${ids.user}` && method === "PUT") {
        const body =
          input instanceof Request
            ? ((await input.clone().json()) as User)
            : (JSON.parse(String(init?.body)) as User);
        expect(body.positionId).toBe(ids.newPosition);
        storedUser = { ...storedUser, positionId: ids.newPosition };
        storedPositions = storedPositions.map((position) => {
          if (position.id === ids.oldPosition) return { ...position, occupant: null };
          if (position.id === ids.newPosition) {
            return {
              ...position,
              occupant: { id: user.id, fullName: user.fullName, email: user.email },
            };
          }
          return position;
        });
        return json(storedUser);
      }
      return json({}, 404);
    });
    renderPage(fetchMock);

    await screen.findByRole("row", { name: /Ada Lovelace/ });
    fireEvent.click(screen.getByRole("button", { name: "Edit Ada Lovelace" }));
    fireEvent.mouseDown(await screen.findByRole("combobox", { name: "Position" }));
    fireEvent.click(
      screen.getByRole("option", {
        name: "Vacant — Director — Team: Platform — Position 0e147d",
      }),
    );
    fireEvent.click(screen.getByRole("button", { name: "Save changes" }));
    expect(
      fetchMock.mock.calls.filter(
        ([input, init]) =>
          path(input) === `/api/users/${ids.user}` &&
          (init as RequestInit | undefined)?.method === "PUT",
      ),
    ).toHaveLength(0);
    fireEvent.click(
      within(screen.getByRole("dialog", { name: "Move user to vacant position?" })).getByRole(
        "button",
        { name: "Confirm move" },
      ),
    );

    await waitFor(() => expect(positionReads).toBeGreaterThanOrEqual(2));
    await waitFor(() =>
      expect(screen.getByRole("row", { name: /Ada Lovelace/ })).toHaveTextContent(ids.newPosition),
    );
  });

  it("shows a safe generic delete failure for the removed USER_IN_USE response", async () => {
    renderPage(
      vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
        const requestPath = path(input);
        const method = input instanceof Request ? input.method : (init?.method ?? "GET");
        if (requestPath === "/api/session") return json(session);
        if (requestPath === "/api/csrf")
          return json({ parameterName: "_csrf", headerName: "X-XSRF-TOKEN", token: "csrf" });
        if (requestPath === "/api/users") return json(page([user]));
        if (requestPath === "/api/positions") return json(positions);
        if (requestPath === "/api/position-options") return json(positionOptions());
        if (requestPath === "/api/job-roles") return json(roles);
        if (requestPath === "/api/teams") return json(teams);
        if (requestPath === `/api/users/${ids.user}` && method === "DELETE")
          return json({ code: "USER_IN_USE" }, 409);
        return json({}, 404);
      }),
    );
    await screen.findByRole("row", { name: /Ada Lovelace/ });
    fireEvent.click(screen.getByRole("button", { name: "Delete Ada Lovelace" }));
    fireEvent.click(
      within(screen.getByRole("dialog", { name: "Delete user" })).getByRole("button", {
        name: "Delete",
      }),
    );
    expect(await screen.findByRole("alert")).toHaveTextContent("couldn’t delete this user");
    expect(screen.queryByText(/direct reports/i)).toBeNull();
  });

  it("reloads the position catalogue only after a confirmed deletion", async () => {
    let storedUsers = [user];
    let storedPositions = positions;
    let positionReads = 0;
    renderPage(
      vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
        const requestPath = path(input);
        const method = input instanceof Request ? input.method : (init?.method ?? "GET");
        if (requestPath === "/api/session") return json(session);
        if (requestPath === "/api/csrf") {
          return json({ parameterName: "_csrf", headerName: "X-XSRF-TOKEN", token: "csrf" });
        }
        if (requestPath === "/api/job-roles") return json(roles);
        if (requestPath === "/api/teams") return json(teams);
        if (requestPath === "/api/positions") {
          positionReads++;
          return json(storedPositions);
        }
        if (requestPath === "/api/position-options") return json(positionOptions(storedPositions));
        if (requestPath === "/api/users" && method === "GET") return json(page(storedUsers));
        if (requestPath === `/api/users/${ids.user}` && method === "DELETE") {
          storedUsers = [];
          storedPositions = storedPositions.map((position) =>
            position.id === ids.oldPosition ? { ...position, occupant: null } : position,
          );
          return new Response(null, { status: 204 });
        }
        return json({}, 404);
      }),
    );

    await screen.findByRole("row", { name: /Ada Lovelace/ });
    expect(positionReads).toBe(1);
    fireEvent.click(screen.getByRole("button", { name: "Delete Ada Lovelace" }));
    expect(positionReads).toBe(1);
    fireEvent.click(
      within(screen.getByRole("dialog", { name: "Delete user" })).getByRole("button", {
        name: "Delete",
      }),
    );
    await waitFor(() => expect(positionReads).toBeGreaterThanOrEqual(2));
  });
});
