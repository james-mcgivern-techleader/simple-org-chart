import { act, fireEvent, screen, waitFor, within } from "@testing-library/react";
import { MemoryRouter, Route, Routes, useLocation, useNavigate } from "react-router";
import { afterEach, describe, expect, it, vi } from "vitest";

import { AuthBoundary } from "../../auth/auth-boundary";
import { SessionProvider } from "../../auth/session-context";
import { renderWithTheme } from "../../test/render";
import { REPORTING_CYCLE_MESSAGE } from "../../reporting-cycle";
import {
  ADMINISTRATOR_REQUIRED_MESSAGE,
  SELF_ADMIN_CHANGE_NOT_ALLOWED_MESSAGE,
} from "./administrator-policy";
import type { User } from "./model";
import { UsersPage } from "./users-page";

const authenticatedSession = {
  authenticated: true,
  profileComplete: true,
  user: {
    id: "018f09e0-7c21-7a12-9c4e-1f41d80e147b",
    fullName: "Root User",
    email: "root@example.com",
    roles: ["USER", "ADMIN"],
  },
};

const users: User[] = [
  {
    id: "018f09e0-7c21-7a12-9c4e-1f41d80e147c",
    fullName: "Zoe Zebra",
    email: "alpha@example.com",
    managerId: null,
    teamId: null,
    jobRoleId: null,
    supplierName: null,
    roles: ["USER"],
  },
  {
    id: "018f09e0-7c21-7a12-9c4e-1f41d80e147d",
    fullName: "Ada Lovelace",
    email: "zoe@example.com",
    managerId: null,
    teamId: null,
    jobRoleId: "role-engineer",
    supplierName: "External Partners Ltd",
    roles: ["USER"],
  },
  {
    id: "018f09e0-7c21-7a12-9c4e-1f41d80e147e",
    fullName: "Grace Hopper",
    email: "grace@example.com",
    managerId: null,
    teamId: null,
    jobRoleId: "role-admiral",
    supplierName: null,
    roles: ["USER", "ADMIN"],
  },
];

const currentUser = {
  id: authenticatedSession.user.id,
  fullName: authenticatedSession.user.fullName,
  email: authenticatedSession.user.email,
  managerId: null,
  teamId: null,
  jobRoleId: "role-engineer",
  supplierName: null,
  roles: authenticatedSession.user.roles,
};

const teams = [
  { id: "018f09e0-7c21-7a12-9c4e-1f41d80e1480", name: "Platform", colour: "#ffffff", teamSize: 2 },
  { id: "018f09e0-7c21-7a12-9c4e-1f41d80e1481", name: "Design", colour: "#ffffff", teamSize: 0 },
];

const jobRoles = [
  { id: "role-engineer", name: "Engineer" },
  { id: "role-admiral", name: "Admiral" },
  { id: "role-principal", name: "Principal Engineer" },
];

function jsonResponse(payload: unknown, status = 200): Response {
  return new Response(JSON.stringify(payload), {
    status,
    headers: { "Content-Type": "application/json" },
  });
}

function userPagePayload(
  pageUsers: User[],
  overrides: Partial<{ page: number; size: 25 | 50 | 100; totalElements: number; totalPages: number }> = {},
) {
  const size = overrides.size ?? 25;
  const totalElements = overrides.totalElements ?? pageUsers.length;
  return {
    users: pageUsers,
    page: overrides.page ?? 0,
    size,
    totalElements,
    totalPages: overrides.totalPages ?? (totalElements === 0 ? 0 : Math.ceil(totalElements / size)),
  };
}

function userPageResponse(
  pageUsers: typeof users,
  overrides: Parameters<typeof userPagePayload>[1] = {},
): Response {
  return jsonResponse(userPagePayload(pageUsers, overrides));
}

async function adaptLegacyUserResponse(
  input: RequestInfo | URL,
  init: RequestInit | undefined,
  response: Response,
): Promise<Response> {
  const url = new URL(input instanceof Request ? input.url : input.toString(), window.location.href);
  const method = input instanceof Request ? input.method : init?.method ?? "GET";
  if (method !== "GET" || !response.ok || !url.pathname.startsWith("/api/users")) return response;
  const payload: unknown = await response.clone().json();
  if (!Array.isArray(payload)) return response;
  if (url.pathname === "/api/users/search") return response;
  if (url.pathname === "/api/users") {
    const sizeValue = Number(url.searchParams.get("size") ?? 25);
    const size = sizeValue === 50 || sizeValue === 100 ? sizeValue : 25;
    const page = Number(url.searchParams.get("page") ?? 0);
    const field = url.searchParams.get("searchField") ?? "fullName";
    const query = (url.searchParams.get("query") ?? "").toLocaleLowerCase();
    const healthFilter = url.searchParams.get("healthFilter");
    const teamName = new Map(teams.map((team) => [team.id, team.name]));
    const jobRoleName = new Map(jobRoles.map((role) => [role.id, role.name]));
    const fieldValue = (candidate: User, selectedField: string): string => {
      if (selectedField === "team") return teamName.get(candidate.teamId ?? "") ?? "";
      if (selectedField === "jobRole") return jobRoleName.get(candidate.jobRoleId ?? "") ?? "";
      if (selectedField === "supplierName") return candidate.supplierName ?? "";
      return selectedField === "email" ? candidate.email : candidate.fullName;
    };
    const direction = url.searchParams.get("direction") === "desc" ? -1 : 1;
    const sortField = url.searchParams.get("sort") ?? "fullName";
    const collator = new Intl.Collator(undefined, { numeric: true, sensitivity: "base" });
    const filtered = (payload as typeof users)
      .filter((candidate) => healthFilter !== "without-team" || candidate.teamId === null)
      .filter((candidate) => healthFilter !== "incomplete-profile" || candidate.jobRoleId === null)
      .filter((candidate) => fieldValue(candidate, field).toLocaleLowerCase().includes(query))
      .sort((left, right) => {
        const leftValue = fieldValue(left, sortField);
        const rightValue = fieldValue(right, sortField);
        const missingField = sortField === "team" || sortField === "jobRole" || sortField === "supplierName";
        if (missingField && (leftValue.length === 0) !== (rightValue.length === 0)) {
          return leftValue.length === 0 ? 1 : -1;
        }
        const compared = collator.compare(leftValue, rightValue);
        return compared === 0 ? collator.compare(left.fullName, right.fullName) : compared * direction;
      });
    const pageUsers = filtered.slice(page * size, (page + 1) * size);
    return jsonResponse(userPagePayload(pageUsers, {
      page,
      size,
      totalElements: filtered.length,
      totalPages: filtered.length === 0 ? 0 : Math.ceil(filtered.length / size),
    }));
  }
  const id = decodeURIComponent(url.pathname.slice("/api/users/".length));
  const user = payload.find((candidate) => (
    typeof candidate === "object" && candidate !== null && "id" in candidate && candidate.id === id
  ));
  return user === undefined ? jsonResponse({}, 404) : jsonResponse(user);
}

function deferred<T>(): { promise: Promise<T>; resolve: (value: T) => void } {
  let resolve!: (value: T) => void;
  const promise = new Promise<T>((resolver) => {
    resolve = resolver;
  });
  return { promise, resolve };
}

function requestPath(input: RequestInfo | URL): string {
  if (input instanceof Request) {
    return new URL(input.url).pathname;
  }
  return new URL(input.toString(), window.location.href).pathname;
}

function requestUrl(input: RequestInfo | URL): URL {
  return new URL(input instanceof Request ? input.url : input.toString(), window.location.href);
}

function LocationObserver() {
  const location = useLocation();
  return <output aria-label="Current URL">{location.pathname}{location.search}</output>;
}

function NavigateElsewhereButton() {
  const navigate = useNavigate();
  return <button onClick={() => navigate("/elsewhere")}>Go elsewhere</button>;
}

function ReopenAdaButton() {
  const navigate = useNavigate();
  const location = useLocation();
  return <button onClick={() => {
    const parameters = new URLSearchParams(location.search);
    parameters.set("editUserId", users[1].id);
    navigate(`${location.pathname}?${parameters.toString()}`);
  }}>Reopen Ada</button>;
}

function renderUsers(userResponse: Response | Promise<Response>, initialEntry = "/users"): void {
  vi.stubGlobal(
    "fetch",
    vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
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
        return Promise.resolve(jsonResponse([]));
      }
      if (path === "/api/job-roles") {
        return Promise.resolve(jsonResponse(jobRoles));
      }
      return adaptLegacyUserResponse(input, init, await userResponse);
    }),
  );

  renderWithTheme(
    <SessionProvider>
      <AuthBoundary>
        <MemoryRouter initialEntries={[initialEntry]}>
          <UsersPage />
          <LocationObserver />
        </MemoryRouter>
      </AuthBoundary>
    </SessionProvider>,
  );
}

function renderUsersWithFetch(
  fetchMock: (input: RequestInfo | URL, init?: RequestInit) => Promise<Response>,
  jobRoleResponse: Response | Promise<Response> = jsonResponse(jobRoles),
  teamResponse: Response | Promise<Response> = jsonResponse(teams),
  initialEntry = "/users",
  showReopen = false,
): void {
  vi.stubGlobal("fetch", vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
    const path = requestPath(input);
    if (path === "/api/job-roles") return Promise.resolve(jobRoleResponse);
    if (path === "/api/teams") return Promise.resolve(teamResponse);
    return adaptLegacyUserResponse(input, init, await fetchMock(input, init));
  }));

  renderWithTheme(
    <SessionProvider>
      <AuthBoundary>
        <MemoryRouter initialEntries={[initialEntry]}>
          <UsersPage />
          {showReopen && <ReopenAdaButton />}
          <LocationObserver />
        </MemoryRouter>
      </AuthBoundary>
    </SessionProvider>,
  );
}

function renderedNames(hidden = false): string[] {
  return screen.getAllByRole("row", { hidden }).slice(1).map((row) => (
    within(row).getAllByRole("cell", { hidden })[0].textContent ?? ""
  ));
}

describe("UsersPage", () => {
  afterEach(() => {
    vi.restoreAllMocks();
    vi.unstubAllGlobals();
  });

  it("lists users sorted by full name by default", async () => {
    renderUsers(jsonResponse(users));

    expect(await screen.findByRole("heading", { level: 1, name: "Manage users" })).toBeInTheDocument();
    await screen.findByText("Zoe Zebra");
    expect(renderedNames()).toEqual(["Ada Lovelace", "Grace Hopper", "Zoe Zebra"]);
    expect(screen.getByRole("columnheader", { name: /full name/i })).toHaveAttribute("aria-sort", "ascending");
    expect(screen.getByRole("link", { name: "Back to home" })).toHaveAttribute("href", "/");
    expect(screen.getAllByRole("button", { name: /edit/i })).toHaveLength(3);
  });

  it("requests the initial page, the next page, and a 50-row first page", async () => {
    const collectionRequests: URL[] = [];
    renderUsersWithFetch(async (input) => {
      const url = requestUrl(input);
      if (url.pathname === "/api/session") return jsonResponse(authenticatedSession);
      if (url.pathname === "/api/csrf") return jsonResponse({
        parameterName: "_csrf", headerName: "X-XSRF-TOKEN", token: "csrf-value",
      });
      if (url.pathname === "/api/users") {
        collectionRequests.push(url);
        const page = Number(url.searchParams.get("page"));
        const size = Number(url.searchParams.get("size")) as 25 | 50 | 100;
        return userPageResponse(page === 0 ? [users[1]] : [users[2]], {
          page, size, totalElements: 26, totalPages: size === 25 ? 2 : 1,
        });
      }
      return jsonResponse({}, 404);
    });

    await screen.findByText("Ada Lovelace");
    expect(collectionRequests[0].search).toBe("?page=0&size=25&sort=fullName&direction=asc");
    fireEvent.click(screen.getByRole("button", { name: "Go to next page" }));
    await screen.findByText("Grace Hopper");
    expect(collectionRequests.at(-1)?.searchParams.get("page")).toBe("1");

    fireEvent.mouseDown(screen.getByRole("combobox", { name: "Rows per page:" }));
    fireEvent.click(screen.getByRole("option", { name: "50" }));
    await screen.findByText("Ada Lovelace");
    expect(collectionRequests.at(-1)?.search).toBe("?page=0&size=50&sort=fullName&direction=asc");
  });

  it("resets to page zero when filter, search, search field, or sort changes", async () => {
    const collectionRequests: URL[] = [];
    renderUsersWithFetch(async (input) => {
      const url = requestUrl(input);
      if (url.pathname === "/api/session") return jsonResponse(authenticatedSession);
      if (url.pathname === "/api/csrf") return jsonResponse({
        parameterName: "_csrf", headerName: "X-XSRF-TOKEN", token: "csrf-value",
      });
      if (url.pathname === "/api/users") {
        collectionRequests.push(url);
        const page = Number(url.searchParams.get("page"));
        return userPageResponse(page === 0 ? [users[1]] : [users[2]], {
          page, totalElements: 26, totalPages: 2,
        });
      }
      return jsonResponse({}, 404);
    }, jsonResponse(jobRoles), jsonResponse(teams), "/users?healthFilter=without-team");
    await screen.findByText("Ada Lovelace");

    const goToSecondPage = async () => {
      fireEvent.click(screen.getByRole("button", { name: "Go to next page" }));
      await screen.findByText("Grace Hopper");
    };
    await goToSecondPage();
    fireEvent.click(screen.getByRole("button", { name: "Clear filter" }));
    await waitFor(() => expect(collectionRequests.at(-1)?.searchParams.get("page")).toBe("0"));
    expect(collectionRequests.at(-1)?.searchParams.has("healthFilter")).toBe(false);

    await goToSecondPage();
    fireEvent.change(screen.getByRole("searchbox", { name: "Search users" }), { target: { value: "ada" } });
    await waitFor(() => expect(collectionRequests.at(-1)?.searchParams.get("query")).toBe("ada"));
    expect(collectionRequests.at(-1)?.searchParams.get("page")).toBe("0");

    await goToSecondPage();
    fireEvent.click(screen.getByRole("radio", { name: "Email" }));
    await waitFor(() => expect(collectionRequests.at(-1)?.searchParams.get("searchField")).toBe("email"));
    expect(collectionRequests.at(-1)?.searchParams.get("page")).toBe("0");

    await goToSecondPage();
    fireEvent.click(screen.getByRole("button", { name: "Email" }));
    await waitFor(() => expect(collectionRequests.at(-1)?.searchParams.get("sort")).toBe("email"));
    expect(collectionRequests.at(-1)?.searchParams.get("page")).toBe("0");
  });

  it.each([
    ["without-team", "People without teams", ["Zoe Zebra"]],
    ["incomplete-profile", "Incomplete profiles", ["Grace Hopper", "Zoe Zebra"]],
  ])("applies the allow-listed %s health filter", async (filter, label, expectedNames) => {
    const filterUsers = [
      users[0],
      { ...users[1], teamId: teams[0].id },
      { ...users[2], teamId: teams[0].id, jobRoleId: null },
    ];
    renderUsers(jsonResponse(filterUsers), `/users?healthFilter=${filter}`);

    await screen.findByText(label);
    expect(renderedNames()).toEqual(expectedNames);
    expect(screen.getByRole("button", { name: "Clear filter" })).toBeInTheDocument();
  });

  it("keeps deep-linked editing independent from the filter and clears only healthFilter", async () => {
    const filterUsers = [users[0], { ...users[1], teamId: teams[0].id }, users[2]];
    renderUsers(
      jsonResponse(filterUsers),
      `/users?healthFilter=without-team&editUserId=${users[1].id}`,
    );

    expect(await screen.findByRole("dialog", { name: "Edit user" })).toBeInTheDocument();
    expect(screen.getByRole("textbox", { name: "Name" })).toHaveValue("Ada Lovelace");
    expect(renderedNames(true)).not.toContain("Ada Lovelace");

    fireEvent.click(screen.getByRole("button", { name: "Clear filter", hidden: true }));

    expect(screen.getByLabelText("Current URL"))
      .toHaveTextContent(`/users?editUserId=${users[1].id}`);
    expect(screen.getByRole("dialog", { name: "Edit user" })).toBeInTheDocument();
    await waitFor(() => expect(renderedNames(true)).toEqual(["Ada Lovelace", "Grace Hopper", "Zoe Zebra"]));
  });

  it("ignores an unknown health filter without showing an invalid-filter warning", async () => {
    renderUsers(jsonResponse(users), "/users?healthFilter=matrix-branch");

    await screen.findByText("Zoe Zebra");
    expect(renderedNames()).toEqual(["Ada Lovelace", "Grace Hopper", "Zoe Zebra"]);
    expect(screen.queryByRole("button", { name: "Clear filter" })).toBeNull();
    expect(screen.queryByText(/invalid filter/i)).toBeNull();
  });

  it("does not show a CSV import action", async () => {
    renderUsers(jsonResponse(users));

    expect(await screen.findByRole("button", { name: "Create user" })).toHaveClass("MuiButton-contained");
    expect(screen.queryByRole("link", { name: "Import CSV" })).toBeNull();
  });

  it("filters by the selected field with full name selected by default", async () => {
    const usersWithTeams = [
      { ...users[0], teamId: teams[0].id },
      { ...users[1], teamId: teams[1].id },
      users[2],
    ];
    const fetchMock = vi.fn((input: RequestInfo | URL) => {
      const path = requestPath(input);
      if (path === "/api/session") return Promise.resolve(jsonResponse(authenticatedSession));
      if (path === "/api/csrf") {
        return Promise.resolve(jsonResponse({
          parameterName: "_csrf",
          headerName: "X-XSRF-TOKEN",
          token: "csrf-value",
        }));
      }
      if (path === "/api/teams") return Promise.resolve(jsonResponse(teams));
      return Promise.resolve(jsonResponse(usersWithTeams));
    });
    renderUsersWithFetch(fetchMock);
    await screen.findByText("Zoe Zebra");
    const search = screen.getByRole("searchbox", { name: "Search users" });
    const fullName = screen.getByRole("radio", { name: "Full name" });

    expect(fullName).toBeChecked();

    fireEvent.change(search, { target: { value: "LOVEL" } });
    await waitFor(() => expect(renderedNames()).toEqual(["Ada Lovelace"]));

    fireEvent.change(search, { target: { value: "alpha@" } });
    fireEvent.click(screen.getByRole("radio", { name: "Email" }));
    await waitFor(() => expect(renderedNames()).toEqual(["Zoe Zebra"]));

    fireEvent.change(search, { target: { value: "plat" } });
    fireEvent.click(screen.getByRole("radio", { name: "Team" }));
    await waitFor(() => expect(renderedNames()).toEqual(["Zoe Zebra"]));

    fireEvent.change(search, { target: { value: "ADMIR" } });
    fireEvent.click(screen.getByRole("radio", { name: "Job role" }));
    await waitFor(() => expect(renderedNames()).toEqual(["Grace Hopper"]));
  });

  it("shows a filtered empty state and restores every row when the search is cleared", async () => {
    renderUsers(jsonResponse(users));
    await screen.findByText("Zoe Zebra");
    const search = screen.getByRole("searchbox", { name: "Search users" });

    fireEvent.change(search, { target: { value: "no matching user" } });

    expect(await screen.findByText("No users match your search.")).toBeInTheDocument();
    expect(screen.queryByRole("table", { name: "Users" })).toBeNull();

    fireEvent.change(search, { target: { value: "" } });

    await waitFor(() => expect(screen.queryByText("No users match your search.")).toBeNull());
    expect(renderedNames()).toEqual(["Ada Lovelace", "Grace Hopper", "Zoe Zebra"]);
  });

  it("shows progress while users are loading", async () => {
    renderUsers(new Promise(() => undefined));

    await screen.findByRole("heading", { level: 1, name: "Manage users" });
    expect(screen.getByRole("progressbar", { name: "Loading users" })).toBeInTheDocument();
  });

  it("starts users, teams, and job-role catalogue requests independently", async () => {
    const pendingUsers = deferred<Response>();
    const pendingTeams = deferred<Response>();
    const pendingJobRoles = deferred<Response>();
    const requested = new Set<string>();
    const fetchMock = vi.fn((input: RequestInfo | URL) => {
      const path = requestPath(input);
      if (path === "/api/session") return Promise.resolve(jsonResponse(authenticatedSession));
      if (path === "/api/csrf") {
        return Promise.resolve(jsonResponse({
          parameterName: "_csrf",
          headerName: "X-XSRF-TOKEN",
          token: "csrf-value",
        }));
      }
      requested.add(path);
      if (path === "/api/users") return pendingUsers.promise;
      if (path === "/api/teams") return pendingTeams.promise;
      if (path === "/api/job-roles") return pendingJobRoles.promise;
      return Promise.resolve(jsonResponse({}, 404));
    });
    vi.stubGlobal("fetch", fetchMock);
    renderWithTheme(
      <SessionProvider>
        <AuthBoundary>
          <MemoryRouter><UsersPage /></MemoryRouter>
        </AuthBoundary>
      </SessionProvider>,
    );

    await waitFor(() => expect(requested).toEqual(new Set([
      "/api/users",
      "/api/teams",
      "/api/job-roles",
    ])));

    pendingUsers.resolve(jsonResponse(users));
    pendingTeams.resolve(jsonResponse(teams));
    pendingJobRoles.resolve(jsonResponse(jobRoles));
  });

  it("enables user creation only after the current user list is loaded", async () => {
    let resolveUsers!: (response: Response) => void;
    const userResponse = new Promise<Response>((resolve) => {
      resolveUsers = resolve;
    });
    renderUsers(userResponse);

    const createButton = await screen.findByRole("button", { name: "Create user" });
    expect(createButton).toBeDisabled();

    resolveUsers(jsonResponse(users));

    await waitFor(() => expect(createButton).toBeEnabled());
  });

  it("sorts users by email when the email heading is selected", async () => {
    renderUsers(jsonResponse(users));
    await screen.findByText("Zoe Zebra");

    fireEvent.click(screen.getByRole("button", { name: /email/i }));

    await waitFor(() => expect(renderedNames()).toEqual(["Zoe Zebra", "Grace Hopper", "Ada Lovelace"]));
    expect(screen.getByRole("columnheader", { name: /email/i })).toHaveAttribute("aria-sort", "ascending");
  });

  it("sorts users by job role with missing roles last", async () => {
    renderUsers(jsonResponse(users));
    await screen.findByText("Zoe Zebra");

    fireEvent.click(screen.getByRole("button", { name: /job role/i }));

    await waitFor(() => expect(renderedNames()).toEqual(["Grace Hopper", "Ada Lovelace", "Zoe Zebra"]));
    expect(screen.getByRole("columnheader", { name: /job role/i })).toHaveAttribute("aria-sort", "ascending");
  });

  it("shows team names and sorts users by team with unassigned users last", async () => {
    const usersWithTeams = [
      { ...users[0], teamId: teams[0].id },
      { ...users[1], teamId: teams[1].id },
      users[2],
    ];
    const fetchMock = vi.fn((input: RequestInfo | URL) => {
      const path = requestPath(input);
      if (path === "/api/session") return Promise.resolve(jsonResponse(authenticatedSession));
      if (path === "/api/csrf") {
        return Promise.resolve(jsonResponse({
          parameterName: "_csrf",
          headerName: "X-XSRF-TOKEN",
          token: "csrf-value",
        }));
      }
      if (path === "/api/teams") return Promise.resolve(jsonResponse(teams));
      return Promise.resolve(jsonResponse(usersWithTeams));
    });
    renderUsersWithFetch(fetchMock);

    const adaRow = (await screen.findByText("Ada Lovelace")).closest("tr");
    const zoeRow = screen.getByText("Zoe Zebra").closest("tr");
    const graceRow = screen.getByText("Grace Hopper").closest("tr");
    expect(within(adaRow!).getByRole("cell", { name: "Design" })).toBeInTheDocument();
    expect(within(zoeRow!).getByRole("cell", { name: "Platform" })).toBeInTheDocument();
    expect(within(graceRow!).getAllByRole("cell")[2]).toHaveTextContent("—");

    fireEvent.click(screen.getByRole("button", { name: /team/i }));

    await waitFor(() => expect(renderedNames()).toEqual(["Ada Lovelace", "Zoe Zebra", "Grace Hopper"]));
    expect(screen.getByRole("columnheader", { name: /team/i })).toHaveAttribute("aria-sort", "ascending");
  });

  it("reverses the active sort when its heading is selected again", async () => {
    renderUsers(jsonResponse(users));
    await screen.findByText("Zoe Zebra");

    fireEvent.click(screen.getByRole("button", { name: /full name/i }));

    await waitFor(() => expect(renderedNames()).toEqual(["Zoe Zebra", "Grace Hopper", "Ada Lovelace"]));
    expect(screen.getByRole("columnheader", { name: /full name/i })).toHaveAttribute("aria-sort", "descending");
  });

  it("shows an empty state when there are no users", async () => {
    renderUsers(jsonResponse([]));

    expect(await screen.findByText("No users found.")).toBeInTheDocument();
    expect(screen.queryByRole("table")).toBeNull();
  });

  it("shows an error when users cannot be loaded", async () => {
    renderUsers(jsonResponse({ message: "Database detail" }, 500));

    expect(await screen.findByRole("alert")).toHaveTextContent(
      "We couldn’t load users. Please try again.",
    );
    expect(screen.queryByText("Database detail")).toBeNull();
  });

  it("stops loading when access to the user list is denied", async () => {
    renderUsers(new Response(null, { status: 403 }));

    expect(await screen.findByText("We couldn’t load users. Please try again.")).toBeInTheDocument();
    expect(screen.queryByRole("progressbar", { name: "Loading users" })).toBeNull();
  });

  it("renders unresolved job-role IDs explicitly", async () => {
    renderUsers(jsonResponse([
      {
        ...users[0],
        jobRoleId: "missing-role",
      },
    ]));

    const zoeRow = (await screen.findByText("Zoe Zebra")).closest("tr");
    expect(within(zoeRow!).getAllByRole("cell")[3]).toHaveTextContent("Unknown job role");
  });

  it.each([
    ["teams", jsonResponse(jobRoles), jsonResponse([{ id: "team-only" }])],
    ["job roles", jsonResponse([{ id: "role-only" }]), jsonResponse(teams)],
  ])("rejects a malformed %s catalogue and keeps creation disabled", async (
    _catalogue,
    jobRoleResponse,
    teamResponse,
  ) => {
    const fetchMock = vi.fn((input: RequestInfo | URL) => {
      const path = requestPath(input);
      if (path === "/api/session") return Promise.resolve(jsonResponse(authenticatedSession));
      if (path === "/api/csrf") {
        return Promise.resolve(jsonResponse({
          parameterName: "_csrf",
          headerName: "X-XSRF-TOKEN",
          token: "csrf-value",
        }));
      }
      return Promise.resolve(jsonResponse(users));
    });
    renderUsersWithFetch(fetchMock, jobRoleResponse, teamResponse);

    await screen.findByText("Ada Lovelace");
    expect(screen.getByRole("button", { name: "Create user" })).toBeDisabled();
    expect(screen.getByRole("alert")).toHaveTextContent(
      _catalogue === "teams"
        ? "We couldn’t load teams. Please try again."
        : "We couldn’t load job roles. Please try again.",
    );
  });

  it("explains both catalogue failures when there are no users to edit", async () => {
    const fetchMock = vi.fn((input: RequestInfo | URL) => {
      const path = requestPath(input);
      if (path === "/api/session") return Promise.resolve(jsonResponse(authenticatedSession));
      if (path === "/api/csrf") {
        return Promise.resolve(jsonResponse({
          parameterName: "_csrf",
          headerName: "X-XSRF-TOKEN",
          token: "csrf-value",
        }));
      }
      return Promise.resolve(jsonResponse([]));
    });
    renderUsersWithFetch(fetchMock, jsonResponse({}, 500), jsonResponse({}, 500));

    await screen.findByText("No users found.");
    expect(screen.getByText("We couldn’t load teams. Please try again.")).toBeInTheDocument();
    expect(screen.getByText("We couldn’t load job roles. Please try again.")).toBeInTheDocument();
  });

  it("prevents saving a user whose non-null job-role ID cannot be resolved", async () => {
    renderUsers(jsonResponse([{ ...users[1], jobRoleId: "missing-role" }]));
    const adaRow = (await screen.findByText("Ada Lovelace")).closest("tr");
    fireEvent.click(within(adaRow!).getByRole("button", { name: "Edit Ada Lovelace" }));

    expect(screen.getByRole("alert")).toHaveTextContent("couldn’t resolve this job role");
    expect(screen.getByRole("button", { name: "Save changes" })).toBeDisabled();
  });

  it("does not load or display the page for a user without the admin role", async () => {
    const fetchMock = vi.fn((input: RequestInfo | URL) => {
      const path = requestPath(input);
      if (path === "/api/session") {
        return Promise.resolve(jsonResponse({
          authenticated: true,
          profileComplete: true,
          user: { ...authenticatedSession.user, roles: ["USER"] },
        }));
      }
      if (path === "/api/csrf") {
        return Promise.resolve(jsonResponse({
          parameterName: "_csrf",
          headerName: "X-XSRF-TOKEN",
          token: "csrf-value",
        }));
      }
      return Promise.resolve(jsonResponse(users));
    });
    renderUsersWithFetch(fetchMock);

    expect(await screen.findByRole("heading", { name: "Access denied" })).toBeInTheDocument();
    expect(screen.queryByRole("heading", { name: "Manage users" })).toBeNull();
    expect(fetchMock.mock.calls.some(([input]) => requestPath(input) === "/api/users")).toBe(false);
    const requests = vi.mocked(fetch).mock.calls.map(([input]) => requestPath(input));
    expect(requests).not.toContain("/api/teams");
    expect(requests).not.toContain("/api/job-roles");
  });

  it("opens an edit dialog populated with the selected user", async () => {
    renderUsers(jsonResponse(users));
    const adaRow = (await screen.findByText("Ada Lovelace")).closest("tr");

    fireEvent.click(within(adaRow!).getByRole("button", { name: "Edit Ada Lovelace" }));

    expect(screen.getByRole("dialog", { name: "Edit user" })).toBeInTheDocument();
    expect(screen.getByRole("textbox", { name: "Name" })).toHaveValue("Ada Lovelace");
    expect(screen.getByRole("textbox", { name: "Email" }))
      .toHaveValue("zoe@example.com");
    expect(screen.getByRole("textbox", { name: "Email" })).toBeDisabled();
    expect(screen.getByRole("combobox", { name: "Manager name" })).toHaveValue("");
    expect(screen.getByRole("combobox", { name: "Team" })).toHaveValue("");
    expect(screen.getByRole("combobox", { name: "Job role" })).toHaveValue("Engineer");
    expect(screen.getByRole("checkbox", { name: "USER" })).toBeChecked();
    expect(screen.getByRole("checkbox", { name: "ADMIN" })).not.toBeChecked();
  });

  it("waits for every dependency before opening a deep-linked edit dialog", async () => {
    const usersResponse = deferred<Response>();
    const teamsResponse = deferred<Response>();
    const jobRolesResponse = deferred<Response>();
    const fetchMock = vi.fn((input: RequestInfo | URL) => {
      const path = requestPath(input);
      if (path === "/api/session") return Promise.resolve(jsonResponse(authenticatedSession));
      if (path === "/api/csrf") {
        return Promise.resolve(jsonResponse({
          parameterName: "_csrf",
          headerName: "X-XSRF-TOKEN",
          token: "csrf-value",
        }));
      }
      return usersResponse.promise;
    });
    renderUsersWithFetch(
      fetchMock,
      jobRolesResponse.promise,
      teamsResponse.promise,
      `/users?view=compact&editUserId=${users[1].id}`,
    );

    expect(screen.queryByRole("dialog", { name: "Edit user" })).toBeNull();
    usersResponse.resolve(jsonResponse(users));
    await screen.findByText("Ada Lovelace");
    expect(screen.queryByRole("dialog", { name: "Edit user" })).toBeNull();
    teamsResponse.resolve(jsonResponse(teams));
    await waitFor(() => expect(screen.queryByRole("dialog", { name: "Edit user" })).toBeNull());
    jobRolesResponse.resolve(jsonResponse(jobRoles));

    expect(await screen.findByRole("dialog", { name: "Edit user" })).toBeInTheDocument();
    expect(screen.getByRole("textbox", { name: "Name" })).toHaveValue("Ada Lovelace");
    expect(screen.getAllByRole("dialog", { name: "Edit user" })).toHaveLength(1);
    expect(screen.getByLabelText("Current URL"))
      .toHaveTextContent(`/users?view=compact&editUserId=${users[1].id}`);
  });

  it("closes a deep-linked edit dialog without leaving Manage Users", async () => {
    renderUsers(jsonResponse(users), `/users?view=compact&editUserId=${users[1].id}`);
    expect(await screen.findByRole("dialog", { name: "Edit user" })).toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: "Cancel" }));

    await waitFor(() => expect(screen.queryByRole("dialog", { name: "Edit user" })).toBeNull());
    expect(screen.getByLabelText("Current URL")).toHaveTextContent("/users?view=compact");
    expect(screen.getByRole("heading", { name: "Manage users" })).toBeInTheDocument();
  });

  it("saves a deep-linked user and stays on Manage Users without the edit parameter", async () => {
    let storedUsers = users;
    const fetchMock = vi.fn((input: RequestInfo | URL, init?: RequestInit) => {
      const path = requestPath(input);
      if (path === "/api/session") return Promise.resolve(jsonResponse(authenticatedSession));
      if (path === "/api/csrf") {
        return Promise.resolve(jsonResponse({
          parameterName: "_csrf",
          headerName: "X-XSRF-TOKEN",
          token: "csrf-value",
        }));
      }
      if (path === `/api/users/${users[1].id}`) {
        const request = input instanceof Request ? input : new Request(input, init);
        expect(request.method).toBe("PUT");
        const updated = { ...users[1], fullName: "Ada Byron" };
        storedUsers = storedUsers.map((user) => user.id === updated.id ? updated : user);
        return Promise.resolve(jsonResponse(updated));
      }
      return Promise.resolve(jsonResponse(storedUsers));
    });
    renderUsersWithFetch(
      fetchMock,
      jsonResponse(jobRoles),
      jsonResponse(teams),
      `/users?view=compact&editUserId=${users[1].id}`,
    );
    const name = await screen.findByRole("textbox", { name: "Name" });
    fireEvent.change(name, { target: { value: "Ada Byron" } });

    fireEvent.click(screen.getByRole("button", { name: "Save changes" }));

    expect(await screen.findByText("Ada Byron")).toBeInTheDocument();
    await waitFor(() => expect(screen.queryByRole("dialog", { name: "Edit user" })).toBeNull());
    expect(screen.getByLabelText("Current URL")).toHaveTextContent("/users?view=compact");
  });

  it("keeps a failed deep-linked save open and preserves its URL", async () => {
    const fetchMock = vi.fn((input: RequestInfo | URL) => {
      const path = requestPath(input);
      if (path === "/api/session") return Promise.resolve(jsonResponse(authenticatedSession));
      if (path === "/api/csrf") {
        return Promise.resolve(jsonResponse({
          parameterName: "_csrf",
          headerName: "X-XSRF-TOKEN",
          token: "csrf-value",
        }));
      }
      if (path.startsWith("/api/users/")) return Promise.resolve(jsonResponse({}, 500));
      return Promise.resolve(jsonResponse(users));
    });
    renderUsersWithFetch(
      fetchMock,
      jsonResponse(jobRoles),
      jsonResponse(teams),
      `/users?view=compact&editUserId=${users[1].id}`,
    );
    expect(await screen.findByRole("dialog", { name: "Edit user" })).toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: "Save changes" }));

    expect(await screen.findByText("We couldn’t save this user. Please try again.")).toBeInTheDocument();
    expect(screen.getByRole("dialog", { name: "Edit user" })).toBeInTheDocument();
    expect(screen.getByLabelText("Current URL"))
      .toHaveTextContent(`/users?view=compact&editUserId=${users[1].id}`);
  });

  it("refetches an off-page user when the edit dialog is reopened after saving", async () => {
    let storedUser = { ...users[1], teamId: teams[0].id };
    let detailGets = 0;
    const fetchMock = vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
      const path = requestPath(input);
      const method = input instanceof Request ? input.method : init?.method ?? "GET";
      if (path === "/api/session") return jsonResponse(authenticatedSession);
      if (path === "/api/csrf") return jsonResponse({
        parameterName: "_csrf", headerName: "X-XSRF-TOKEN", token: "csrf-value",
      });
      if (path === `/api/users/${users[1].id}` && method === "GET") {
        detailGets++;
        return jsonResponse(storedUser);
      }
      if (path === `/api/users/${users[1].id}` && method === "PUT") {
        storedUser = { ...storedUser, fullName: "Ada Byron" };
        return jsonResponse(storedUser);
      }
      return jsonResponse([users[0], storedUser, users[2]]);
    });
    renderUsersWithFetch(
      fetchMock,
      jsonResponse(jobRoles),
      jsonResponse(teams),
      `/users?healthFilter=without-team&editUserId=${users[1].id}`,
      true,
    );
    const name = await screen.findByRole("textbox", { name: "Name" });
    fireEvent.change(name, { target: { value: "Ada Byron" } });
    fireEvent.click(screen.getByRole("button", { name: "Save changes" }));
    await waitFor(() => expect(screen.queryByRole("dialog", { name: "Edit user" })).toBeNull());

    fireEvent.click(await screen.findByRole("button", { name: "Reopen Ada" }));
    expect(await screen.findByRole("textbox", { name: "Name" })).toHaveValue("Ada Byron");
    expect(detailGets).toBe(2);
  });

  it.each([
    ["ADMINISTRATOR_REQUIRED", ADMINISTRATOR_REQUIRED_MESSAGE],
    ["SELF_ADMIN_CHANGE_NOT_ALLOWED", SELF_ADMIN_CHANGE_NOT_ALLOWED_MESSAGE],
  ] as const)("keeps a deep-linked %s failure open with trusted local copy", async (code, message) => {
    const fetchMock = vi.fn((input: RequestInfo | URL) => {
      const path = requestPath(input);
      if (path === "/api/session") return Promise.resolve(jsonResponse(authenticatedSession));
      if (path === "/api/csrf") {
        return Promise.resolve(jsonResponse({
          parameterName: "_csrf",
          headerName: "X-XSRF-TOKEN",
          token: "csrf-value",
        }));
      }
      if (path.startsWith("/api/users/")) {
        return Promise.resolve(jsonResponse({ code, message: "untrusted server copy" }, 409));
      }
      return Promise.resolve(jsonResponse(users));
    });
    renderUsersWithFetch(
      fetchMock,
      jsonResponse(jobRoles),
      jsonResponse(teams),
      `/users?view=compact&editUserId=${users[1].id}`,
    );
    const name = await screen.findByRole("textbox", { name: "Name" });
    fireEvent.change(name, { target: { value: "Ada Byron" } });
    fireEvent.click(screen.getByRole("button", { name: "Save changes" }));

    expect(await screen.findByRole("alert")).toHaveTextContent(message);
    expect(screen.queryByText("untrusted server copy")).toBeNull();
    expect(screen.getByRole("dialog", { name: "Edit user" })).toBeInTheDocument();
    expect(screen.getByRole("textbox", { name: "Name" })).toHaveValue("Ada Byron");
    expect(screen.getByLabelText("Current URL"))
      .toHaveTextContent(`/users?view=compact&editUserId=${users[1].id}`);
  });

  it("passes reporting-cycle outcomes through create and edit dialogs", async () => {
    const fetchMock = vi.fn((input: RequestInfo | URL, init?: RequestInit) => {
      const path = requestPath(input);
      if (path === "/api/session") return Promise.resolve(jsonResponse(authenticatedSession));
      if (path === "/api/csrf") {
        return Promise.resolve(jsonResponse({
          parameterName: "_csrf",
          headerName: "X-XSRF-TOKEN",
          token: "csrf-value",
        }));
      }
      if (path === "/api/users" && (input instanceof Request ? input.method : init?.method) === "POST") {
        return Promise.resolve(jsonResponse({ code: "REPORTING_CYCLE", message: "untrusted" }, 409));
      }
      if (path === `/api/users/${users[1].id}`) {
        return Promise.resolve(jsonResponse({ code: "REPORTING_CYCLE", message: "untrusted" }, 409));
      }
      return Promise.resolve(jsonResponse(users));
    });
    renderUsersWithFetch(fetchMock);

    const createButton = await screen.findByRole("button", { name: "Create user" });
    await waitFor(() => expect(createButton).toBeEnabled());
    fireEvent.click(createButton);
    fireEvent.change(screen.getByRole("textbox", { name: "Name" }), { target: { value: "Barbara" } });
    fireEvent.change(screen.getByRole("textbox", { name: "Email" }), { target: { value: "barbara@example.com" } });
    const createRole = screen.getByRole("combobox", { name: "Job role" });
    fireEvent.focus(createRole);
    fireEvent.change(createRole, { target: { value: "Eng" } });
    fireEvent.click(await screen.findByRole("option", { name: "Engineer" }));
    fireEvent.click(screen.getByRole("button", { name: "Create" }));
    expect(await screen.findByRole("alert")).toHaveTextContent(REPORTING_CYCLE_MESSAGE);
    expect(screen.getByRole("dialog", { name: "Create user" })).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Cancel" }));

    const adaRow = screen.getByText("Ada Lovelace").closest("tr");
    fireEvent.click(within(adaRow!).getByRole("button", { name: "Edit Ada Lovelace" }));
    fireEvent.click(await screen.findByRole("button", { name: "Save changes" }));
    expect(await screen.findByRole("alert")).toHaveTextContent(REPORTING_CYCLE_MESSAGE);
    expect(screen.getByRole("dialog", { name: "Edit user" })).toBeInTheDocument();
  });

  it.each(["not-a-user", "018f09e0-7c21-7a12-9c4e-1f41d80e1499"])(
    "clears an unavailable deep-linked user %s without dropping other parameters",
    async (editUserId) => {
      renderUsers(jsonResponse(users), `/users?view=compact&editUserId=${editUserId}`);

      expect(await screen.findByText("User could not be found.")).toBeInTheDocument();
      expect(screen.queryByRole("dialog", { name: "Edit user" })).toBeNull();
      expect(screen.getByLabelText("Current URL")).toHaveTextContent("/users?view=compact");
    },
  );

  it("uses the edit-user URL contract for table edit actions", async () => {
    renderUsers(jsonResponse(users), "/users?view=compact");
    const adaRow = (await screen.findByText("Ada Lovelace")).closest("tr");

    fireEvent.click(within(adaRow!).getByRole("button", { name: "Edit Ada Lovelace" }));

    expect(await screen.findByRole("dialog", { name: "Edit user" })).toBeInTheDocument();
    expect(screen.getByLabelText("Current URL"))
      .toHaveTextContent(`/users?view=compact&editUserId=${users[1].id}`);
  });

  it("shows delete actions, disables self-delete, and cancels without a request", async () => {
    const fetchMock = vi.fn(async (input: RequestInfo | URL) => {
      const path = requestPath(input);
      if (path === "/api/session") return jsonResponse(authenticatedSession);
      if (path === "/api/csrf") {
        return jsonResponse({
          parameterName: "_csrf",
          headerName: "X-XSRF-TOKEN",
          token: "csrf-value",
        });
      }
      return jsonResponse([currentUser, users[1]]);
    });
    renderUsersWithFetch(fetchMock);

    const table = await screen.findByRole("table", { name: "Users" });
    const selfRow = within(table).getByText("Root User").closest("tr");
    expect(within(selfRow!).getByRole("button", { name: "Delete Root User" })).toBeDisabled();
    const adaRow = screen.getByText("Ada Lovelace").closest("tr");
    fireEvent.click(within(adaRow!).getByRole("button", { name: "Delete Ada Lovelace" }));
    expect(screen.getByRole("dialog", { name: "Delete user" })).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Cancel" }));

    expect(fetchMock.mock.calls.some(([input]) =>
      input instanceof Request && input.method === "DELETE"
    )).toBe(false);
  });

  it("keeps a failed table deletion available for retry and removes it after success", async () => {
    let deleteAttempts = 0;
    let storedUsers = users;
    const fetchMock = vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
      const path = requestPath(input);
      const method = input instanceof Request ? input.method : init?.method ?? "GET";
      if (path === "/api/session") return jsonResponse(authenticatedSession);
      if (path === "/api/csrf") {
        return jsonResponse({
          parameterName: "_csrf",
          headerName: "X-XSRF-TOKEN",
          token: "csrf-value",
        });
      }
      if (path === `/api/users/${users[1].id}` && method === "DELETE") {
        deleteAttempts++;
        if (deleteAttempts === 1) return jsonResponse({ code: "USER_IN_USE", message: "untrusted" }, 409);
        storedUsers = storedUsers.filter((user) => user.id !== users[1].id);
        return new Response(null, { status: 204 });
      }
      return jsonResponse(storedUsers);
    });
    renderUsersWithFetch(fetchMock);
    const adaRow = (await screen.findByText("Ada Lovelace")).closest("tr");

    fireEvent.click(within(adaRow!).getByRole("button", { name: "Delete Ada Lovelace" }));
    const confirmation = screen.getByRole("dialog", { name: "Delete user" });
    fireEvent.click(within(confirmation).getByRole("button", { name: "Delete" }));
    expect(await within(confirmation).findByRole("alert")).toHaveTextContent("direct reports");
    fireEvent.click(within(confirmation).getByRole("button", { name: "Delete" }));

    await waitFor(() => expect(screen.queryByText("Ada Lovelace")).toBeNull());
    expect(screen.getByText("Zoe Zebra")).toBeInTheDocument();
    expect(deleteAttempts).toBe(2);
  });

  it("returns to the new last page after deleting the final row on a page", async () => {
    let deleted = false;
    const requestedPages: number[] = [];
    renderUsersWithFetch(async (input, init) => {
      const url = requestUrl(input);
      const method = input instanceof Request ? input.method : init?.method ?? "GET";
      if (url.pathname === "/api/session") return jsonResponse(authenticatedSession);
      if (url.pathname === "/api/csrf") return jsonResponse({
        parameterName: "_csrf", headerName: "X-XSRF-TOKEN", token: "csrf-value",
      });
      if (url.pathname === `/api/users/${users[0].id}` && method === "DELETE") {
        deleted = true;
        return new Response(null, { status: 204 });
      }
      if (url.pathname === "/api/users") {
        const page = Number(url.searchParams.get("page"));
        requestedPages.push(page);
        if (page === 1) {
          return userPageResponse(deleted ? [] : [users[0]], {
            page, totalElements: deleted ? 25 : 26, totalPages: deleted ? 1 : 2,
          });
        }
        return userPageResponse([users[1]], {
          page, totalElements: deleted ? 25 : 26, totalPages: deleted ? 1 : 2,
        });
      }
      return jsonResponse({}, 404);
    });
    await screen.findByText("Ada Lovelace");
    fireEvent.click(screen.getByRole("button", { name: "Go to next page" }));
    const zoeRow = (await screen.findByText("Zoe Zebra")).closest("tr");
    fireEvent.click(within(zoeRow!).getByRole("button", { name: "Delete Zoe Zebra" }));
    fireEvent.click(within(screen.getByRole("dialog", { name: "Delete user" }))
      .getByRole("button", { name: "Delete" }));

    await screen.findByText("Ada Lovelace");
    await waitFor(() => expect(requestedPages).toEqual([0, 1, 1, 0]));
  });

  it("deletes from edit mode and closes both dialogs and the edit URL", async () => {
    let storedUsers = users;
    const fetchMock = vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
      const path = requestPath(input);
      const method = input instanceof Request ? input.method : init?.method ?? "GET";
      if (path === "/api/session") return jsonResponse(authenticatedSession);
      if (path === "/api/csrf") {
        return jsonResponse({
          parameterName: "_csrf",
          headerName: "X-XSRF-TOKEN",
          token: "csrf-value",
        });
      }
      if (path === `/api/users/${users[1].id}` && method === "DELETE") {
        storedUsers = storedUsers.filter((user) => user.id !== users[1].id);
        return new Response(null, { status: 204 });
      }
      return jsonResponse(storedUsers);
    });
    renderUsersWithFetch(
      fetchMock,
      jsonResponse(jobRoles),
      jsonResponse(teams),
      `/users?editUserId=${users[1].id}`,
    );
    const editor = await screen.findByRole("dialog", { name: "Edit user" });

    fireEvent.click(within(editor).getByRole("button", { name: "Delete" }));
    const confirmation = screen.getByRole("dialog", { name: "Delete user" });
    fireEvent.click(within(confirmation).getByRole("button", { name: "Delete" }));

    await waitFor(() => expect(screen.queryByRole("dialog", { name: "Delete user" })).toBeNull());
    await waitFor(() => expect(screen.queryByRole("dialog", { name: "Edit user" })).toBeNull());
    expect(screen.getByLabelText("Current URL")).toHaveTextContent("/users");
    expect(screen.queryByText("Ada Lovelace")).toBeNull();
  });

  it("cancels edit-mode deletion without a request or losing the edit draft", async () => {
    const fetchMock = vi.fn(async (input: RequestInfo | URL) => {
      const path = requestPath(input);
      if (path === "/api/session") return jsonResponse(authenticatedSession);
      if (path === "/api/csrf") {
        return jsonResponse({
          parameterName: "_csrf",
          headerName: "X-XSRF-TOKEN",
          token: "csrf-value",
        });
      }
      return jsonResponse(users);
    });
    renderUsersWithFetch(
      fetchMock,
      jsonResponse(jobRoles),
      jsonResponse(teams),
      `/users?editUserId=${users[1].id}`,
    );
    const editor = await screen.findByRole("dialog", { name: "Edit user" });
    const name = within(editor).getByRole("textbox", { name: "Name" });
    fireEvent.change(name, { target: { value: "Ada Byron" } });

    fireEvent.click(within(editor).getByRole("button", { name: "Delete" }));
    fireEvent.click(within(screen.getByRole("dialog", { name: "Delete user" }))
      .getByRole("button", { name: "Cancel" }));

    expect(screen.getByRole("dialog", { name: "Edit user" })).toBeInTheDocument();
    expect(name).toHaveValue("Ada Byron");
    expect(screen.getByLabelText("Current URL"))
      .toHaveTextContent(`/users?editUserId=${users[1].id}`);
    expect(fetchMock.mock.calls.some(([input]) =>
      input instanceof Request && input.method === "DELETE"
    )).toBe(false);
  });

  it("does not navigate back after edit-mode deletion resolves on another page", async () => {
    const deletion = deferred<Response>();
    const fetchMock = vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
      const path = requestPath(input);
      const method = input instanceof Request ? input.method : init?.method ?? "GET";
      if (path === "/api/session") return jsonResponse(authenticatedSession);
      if (path === "/api/csrf") {
        return jsonResponse({
          parameterName: "_csrf",
          headerName: "X-XSRF-TOKEN",
          token: "csrf-value",
        });
      }
      if (path === `/api/users/${users[1].id}` && method === "DELETE") {
        return deletion.promise;
      }
      if (path === "/api/users") return userPageResponse(users);
      if (path === "/api/teams") return jsonResponse(teams);
      if (path === "/api/job-roles") return jsonResponse(jobRoles);
      return jsonResponse(users);
    });
    vi.stubGlobal("fetch", fetchMock);
    renderWithTheme(
      <SessionProvider>
        <AuthBoundary>
          <MemoryRouter initialEntries={[`/users?editUserId=${users[1].id}`]}>
            <NavigateElsewhereButton />
            <Routes>
              <Route path="/users" element={<UsersPage />} />
              <Route path="/elsewhere" element={<p>Elsewhere</p>} />
            </Routes>
            <LocationObserver />
          </MemoryRouter>
        </AuthBoundary>
      </SessionProvider>,
    );
    const editor = await screen.findByRole("dialog", { name: "Edit user" });
    fireEvent.click(within(editor).getByRole("button", { name: "Delete" }));
    fireEvent.click(within(screen.getByRole("dialog", { name: "Delete user" }))
      .getByRole("button", { name: "Delete" }));
    fireEvent.click(screen.getByText("Go elsewhere"));

    expect(screen.getByLabelText("Current URL")).toHaveTextContent("/elsewhere");
    await act(async () => deletion.resolve(new Response(null, { status: 204 })));

    expect(screen.getByLabelText("Current URL")).toHaveTextContent("/elsewhere");
  });

  it.each([
    ["Team", ["Platform", "Design"]],
    ["Job role", ["Engineer", "Admiral", "Principal Engineer"]],
  ] as const)("preserves API order in the %s picker", async (label, expectedOptions) => {
    renderUsersWithFetch(async (input) => {
      const path = requestPath(input);
      if (path === "/api/session") return jsonResponse(authenticatedSession);
      if (path === "/api/csrf") {
        return jsonResponse({
          parameterName: "_csrf",
          headerName: "X-XSRF-TOKEN",
          token: "csrf-value",
        });
      }
      return jsonResponse(users);
    });
    const createButton = await screen.findByRole("button", { name: "Create user" });
    await waitFor(() => expect(createButton).toBeEnabled());
    fireEvent.click(createButton);
    const picker = screen.getByRole("combobox", { name: label });
    fireEvent.keyDown(picker, { key: "ArrowDown" });

    expect((await screen.findAllByRole("option")).map((option) => option.textContent))
      .toEqual(expectedOptions);
  });

  it("preselects and changes the team from the edit-user autocomplete", async () => {
    const userWithTeam = { ...users[1], teamId: teams[0].id };
    let storedUsers = users.map((user, index) => index === 1 ? userWithTeam : user);
    const fetchMock = vi.fn((input: RequestInfo | URL, init?: RequestInit) => {
      const path = requestPath(input);
      if (path === "/api/session") return Promise.resolve(jsonResponse(authenticatedSession));
      if (path === "/api/csrf") {
        return Promise.resolve(jsonResponse({
          parameterName: "_csrf",
          headerName: "X-XSRF-TOKEN",
          token: "csrf-value",
        }));
      }
      if (path === "/api/teams") return Promise.resolve(jsonResponse(teams));
      if (path === `/api/users/${users[1].id}`) {
        const request = input instanceof Request ? input : new Request(input, init);
        if (request.method !== "PUT") return Promise.resolve(jsonResponse({}, 405));
        return request.json().then((body) => {
          expect(body.teamId).toBe(teams[1].id);
          const updated = { ...userWithTeam, teamId: teams[1].id };
          storedUsers = storedUsers.map((user) => user.id === updated.id ? updated : user);
          return jsonResponse(updated);
        });
      }
      return Promise.resolve(jsonResponse(storedUsers));
    });
    renderUsersWithFetch(fetchMock);
    const adaRow = (await screen.findByText("Ada Lovelace")).closest("tr");
    fireEvent.click(within(adaRow!).getByRole("button", { name: "Edit Ada Lovelace" }));

    const teamInput = await screen.findByRole("combobox", { name: "Team" });
    expect(teamInput).toHaveValue("Platform");
    fireEvent.focus(teamInput);
    fireEvent.change(teamInput, { target: { value: "Des" } });
    fireEvent.click(await screen.findByRole("option", { name: "Design" }));
    fireEvent.click(screen.getByRole("button", { name: "Save changes" }));

    await waitFor(() => expect(screen.queryByRole("dialog", { name: "Edit user" })).toBeNull());
    expect(within(screen.getByText("Ada Lovelace").closest("tr")!).getByRole("cell", { name: "Design" }))
      .toBeInTheDocument();
  });

  it("submits null when the current team is explicitly cleared", async () => {
    const userWithTeam = { ...users[1], teamId: teams[0].id };
    const fetchMock = vi.fn((input: RequestInfo | URL, init?: RequestInit) => {
      const path = requestPath(input);
      if (path === "/api/session") return Promise.resolve(jsonResponse(authenticatedSession));
      if (path === "/api/csrf") {
        return Promise.resolve(jsonResponse({
          parameterName: "_csrf",
          headerName: "X-XSRF-TOKEN",
          token: "csrf-value",
        }));
      }
      if (path === "/api/teams") return Promise.resolve(jsonResponse(teams));
      if (path === `/api/users/${users[1].id}`) {
        const request = input instanceof Request ? input : new Request(input, init);
        if (request.method !== "PUT") return Promise.resolve(jsonResponse({}, 405));
        return request.json().then((body) => {
          expect(body.teamId).toBeNull();
          return jsonResponse({ ...userWithTeam, teamId: null });
        });
      }
      return Promise.resolve(jsonResponse(users.map((user, index) => index === 1 ? userWithTeam : user)));
    });
    renderUsersWithFetch(fetchMock);
    const adaRow = (await screen.findByText("Ada Lovelace")).closest("tr");
    fireEvent.click(within(adaRow!).getByRole("button", { name: "Edit Ada Lovelace" }));
    await waitFor(() => expect(screen.getByRole("combobox", { name: "Team" })).toHaveValue("Platform"));

    fireEvent.click(screen.getByRole("button", { name: "Clear team" }));
    fireEvent.click(screen.getByRole("button", { name: "Save changes" }));

    await waitFor(() => expect(screen.queryByRole("dialog", { name: "Edit user" })).toBeNull());
  });

  it("preserves the existing team ID and disables saving when teams cannot be loaded", async () => {
    const userWithTeam = { ...users[1], teamId: teams[0].id };
    const fetchMock = vi.fn((input: RequestInfo | URL, init?: RequestInit) => {
      const path = requestPath(input);
      if (path === "/api/session") return Promise.resolve(jsonResponse(authenticatedSession));
      if (path === "/api/csrf") {
        return Promise.resolve(jsonResponse({
          parameterName: "_csrf",
          headerName: "X-XSRF-TOKEN",
          token: "csrf-value",
        }));
      }
      if (path === "/api/teams") return Promise.resolve(jsonResponse({}, 500));
      if (path === `/api/users/${users[1].id}`) {
        const request = input instanceof Request ? input : new Request(input, init);
        if (request.method !== "PUT") return Promise.resolve(jsonResponse({}, 405));
        return request.json().then((body) => {
          expect(body.teamId).toBe(teams[0].id);
          expect(body.fullName).toBe("Ada Byron");
          return jsonResponse({ ...userWithTeam, fullName: "Ada Byron" });
        });
      }
      return Promise.resolve(jsonResponse(users.map((user, index) => index === 1 ? userWithTeam : user)));
    });
    renderUsersWithFetch(fetchMock, jsonResponse(jobRoles), jsonResponse({}, 500));
    const adaRow = (await screen.findByText("Ada Lovelace")).closest("tr");
    fireEvent.click(within(adaRow!).getByRole("button", { name: "Edit Ada Lovelace" }));
    expect(await screen.findByText(/existing team will be kept unless you clear it/i)).toBeInTheDocument();

    fireEvent.change(screen.getByRole("textbox", { name: "Name" }), { target: { value: "Ada Byron" } });
    expect(screen.getByRole("button", { name: "Save changes" })).toBeDisabled();
  });

  it("creates a user from the shared user dialog and adds it to the sorted table", async () => {
    const createdUser: User = {
      id: "018f09e0-7c21-7a12-9c4e-1f41d80e1483",
      fullName: "Barbara Liskov",
      email: "barbara@example.com",
      managerId: null,
      teamId: teams[0].id,
      jobRoleId: "role-principal",
      supplierName: null,
      roles: ["USER"],
    };
    let storedUsers = users;
    const fetchMock = vi.fn((input: RequestInfo | URL, init?: RequestInit) => {
      const path = requestPath(input);
      if (path === "/api/session") return Promise.resolve(jsonResponse(authenticatedSession));
      if (path === "/api/csrf") {
        return Promise.resolve(jsonResponse({
          parameterName: "_csrf",
          headerName: "X-XSRF-TOKEN",
          token: "csrf-value",
        }));
      }
      if (path === "/api/teams") return Promise.resolve(jsonResponse(teams));
      if (path === "/api/users" && (input instanceof Request ? input.method : init?.method) === "POST") {
        const request = input instanceof Request ? input : new Request(input, init);
        expect(request.headers.get("X-XSRF-TOKEN")).toBe("csrf-value");
        return request.json().then((body) => {
          expect(body).toEqual({
            fullName: "Barbara Liskov",
            email: "barbara@example.com",
            managerId: null,
            teamId: teams[0].id,
            jobRoleId: "role-principal",
            supplierName: null,
            roles: ["USER"],
          });
          storedUsers = [...storedUsers, createdUser];
          return jsonResponse(createdUser, 201);
        });
      }
      return Promise.resolve(jsonResponse(storedUsers));
    });
    renderUsersWithFetch(fetchMock);

    const createButton = await screen.findByRole("button", { name: "Create user" });
    await waitFor(() => expect(createButton).toBeEnabled());
    fireEvent.click(createButton);

    expect(screen.getByRole("dialog", { name: "Create user" })).toBeInTheDocument();
    expect(screen.getByRole("textbox", { name: "Name" })).toHaveValue("");
    expect(screen.getByRole("textbox", { name: "Email" })).toHaveValue("");
    expect(screen.getByRole("textbox", { name: "Email" })).toBeEnabled();
    expect(screen.getByRole("combobox", { name: "Manager name" })).toHaveValue("");
    expect(screen.getByRole("combobox", { name: "Team" })).toHaveValue("");
    expect(screen.getByRole("combobox", { name: "Job role" })).toHaveValue("");
    expect(screen.getByRole("checkbox", { name: "USER" })).toBeChecked();
    expect(screen.getByRole("checkbox", { name: "ADMIN" })).not.toBeChecked();

    fireEvent.change(screen.getByRole("textbox", { name: "Name" }), {
      target: { value: "Barbara Liskov" },
    });
    fireEvent.change(screen.getByRole("textbox", { name: "Email" }), {
      target: { value: "barbara@example.com" },
    });
    const teamInput = screen.getByRole("combobox", { name: "Team" });
    fireEvent.focus(teamInput);
    fireEvent.change(teamInput, { target: { value: "Plat" } });
    fireEvent.click(await screen.findByRole("option", { name: "Platform" }));
    const jobRoleInput = screen.getByRole("combobox", { name: "Job role" });
    fireEvent.focus(jobRoleInput);
    fireEvent.change(jobRoleInput, { target: { value: "Principal" } });
    fireEvent.click(await screen.findByRole("option", { name: "Principal Engineer" }));
    fireEvent.click(screen.getByRole("button", { name: "Create" }));

    await waitFor(() => expect(screen.queryByRole("dialog")).toBeNull());
    await screen.findByText("barbara@example.com");
    expect(renderedNames()).toEqual(["Ada Lovelace", "Barbara Liskov", "Grace Hopper", "Zoe Zebra"]);
  });

  it("resolves the existing manager by ID instead of using the table data", async () => {
    const usersWithManager = users.map((user, index) => index === 1
      ? { ...user, managerId: users[2].id }
      : user);
    const resolvedManager = { ...users[2], fullName: "Grace Manager (fresh)" };
    const fetchMock = vi.fn((input: RequestInfo | URL) => {
      const path = requestPath(input);
      if (path === "/api/session") return Promise.resolve(jsonResponse(authenticatedSession));
      if (path === "/api/csrf") {
        return Promise.resolve(jsonResponse({
          parameterName: "_csrf",
          headerName: "X-XSRF-TOKEN",
          token: "csrf-value",
        }));
      }
      if (path === `/api/users/${users[2].id}`) {
        return Promise.resolve(jsonResponse(resolvedManager));
      }
      return Promise.resolve(jsonResponse(usersWithManager));
    });
    renderUsersWithFetch(fetchMock);
    const adaRow = (await screen.findByText("Ada Lovelace")).closest("tr");

    fireEvent.click(within(adaRow!).getByRole("button", { name: "Edit Ada Lovelace" }));

    await waitFor(() => expect(screen.getByRole("combobox", { name: "Manager name" }))
      .toHaveValue("Grace Manager (fresh)"));
    expect(fetchMock.mock.calls.filter(([input]) => (
      requestPath(input) === `/api/users/${users[2].id}`
    ))).toHaveLength(1);
    expect(fetchMock.mock.calls.some(([input]) => requestPath(input) === "/api/users/search")).toBe(false);
  });

  it("submits null after the existing manager is explicitly cleared", async () => {
    const usersWithManager = users.map((user, index) => index === 1
      ? { ...user, managerId: users[2].id }
      : user);
    const fetchMock = vi.fn((input: RequestInfo | URL, init?: RequestInit) => {
      const path = requestPath(input);
      if (path === "/api/session") return Promise.resolve(jsonResponse(authenticatedSession));
      if (path === "/api/csrf") {
        return Promise.resolve(jsonResponse({
          parameterName: "_csrf",
          headerName: "X-XSRF-TOKEN",
          token: "csrf-value",
        }));
      }
      if (path === `/api/users/${users[2].id}`) return Promise.resolve(jsonResponse(users[2]));
      if (path === `/api/users/${users[1].id}`) {
        const actualRequest = input instanceof Request ? input : new Request(input, init);
        if (actualRequest.method !== "PUT") return Promise.resolve(jsonResponse({}, 405));
        return actualRequest.json().then((body) => {
          expect(body.managerId).toBeNull();
          return jsonResponse({ ...usersWithManager[1], managerId: null });
        });
      }
      return Promise.resolve(jsonResponse(usersWithManager));
    });
    renderUsersWithFetch(fetchMock);
    const adaRow = (await screen.findByText("Ada Lovelace")).closest("tr");
    fireEvent.click(within(adaRow!).getByRole("button", { name: "Edit Ada Lovelace" }));
    await waitFor(() => expect(screen.getByRole("combobox", { name: "Manager name" })).toHaveValue("Grace Hopper"));

    fireEvent.click(screen.getByRole("button", { name: "Clear manager" }));
    fireEvent.click(screen.getByRole("button", { name: "Save changes" }));

    await waitFor(() => expect(screen.queryByRole("dialog", { name: "Edit user" })).toBeNull());
  });

  it("submits null after the existing manager name is manually deleted", async () => {
    const usersWithManager = users.map((user, index) => index === 1
      ? { ...user, managerId: users[2].id }
      : user);
    const fetchMock = vi.fn((input: RequestInfo | URL, init?: RequestInit) => {
      const path = requestPath(input);
      if (path === "/api/session") return Promise.resolve(jsonResponse(authenticatedSession));
      if (path === "/api/csrf") {
        return Promise.resolve(jsonResponse({
          parameterName: "_csrf",
          headerName: "X-XSRF-TOKEN",
          token: "csrf-value",
        }));
      }
      if (path === `/api/users/${users[2].id}`) return Promise.resolve(jsonResponse(users[2]));
      if (path === `/api/users/${users[1].id}`) {
        const actualRequest = input instanceof Request ? input : new Request(input, init);
        if (actualRequest.method !== "PUT") return Promise.resolve(jsonResponse({}, 405));
        return actualRequest.json().then((body) => {
          expect(body.managerId).toBeNull();
          return jsonResponse({ ...usersWithManager[1], managerId: null });
        });
      }
      return Promise.resolve(jsonResponse(usersWithManager));
    });
    renderUsersWithFetch(fetchMock);
    const adaRow = (await screen.findByText("Ada Lovelace")).closest("tr");
    fireEvent.click(within(adaRow!).getByRole("button", { name: "Edit Ada Lovelace" }));
    const input = screen.getByRole("combobox", { name: "Manager name" });
    await waitFor(() => expect(input).toHaveValue("Grace Hopper"));

    fireEvent.change(input, { target: { value: "Grace Hoppe" } });
    fireEvent.change(input, { target: { value: "" } });
    fireEvent.click(screen.getByRole("button", { name: "Save changes" }));

    await waitFor(() => expect(screen.queryByRole("dialog", { name: "Edit user" })).toBeNull());
  });

  it("preserves the existing manager ID when resolution fails and another field is edited", async () => {
    const usersWithManager = users.map((user, index) => index === 1
      ? { ...user, managerId: users[2].id }
      : user);
    let storedUsers = usersWithManager;
    const fetchMock = vi.fn((input: RequestInfo | URL, init?: RequestInit) => {
      const path = requestPath(input);
      if (path === "/api/session") return Promise.resolve(jsonResponse(authenticatedSession));
      if (path === "/api/csrf") {
        return Promise.resolve(jsonResponse({
          parameterName: "_csrf",
          headerName: "X-XSRF-TOKEN",
          token: "csrf-value",
        }));
      }
      if (path === `/api/users/${users[2].id}`) return Promise.resolve(jsonResponse({}, 500));
      if (path === `/api/users/${users[1].id}`) {
        const actualRequest = input instanceof Request ? input : new Request(input, init);
        if (actualRequest.method !== "PUT") return Promise.resolve(jsonResponse({}, 405));
        return actualRequest.json().then((body) => {
          expect(body.managerId).toBe(users[2].id);
          expect(body.fullName).toBe("Ada Byron");
          const updated = { ...usersWithManager[1], fullName: "Ada Byron" };
          storedUsers = storedUsers.map((user) => user.id === updated.id ? updated : user);
          return jsonResponse(updated);
        });
      }
      return Promise.resolve(jsonResponse(storedUsers));
    });
    renderUsersWithFetch(fetchMock);
    const adaRow = (await screen.findByText("Ada Lovelace")).closest("tr");
    fireEvent.click(within(adaRow!).getByRole("button", { name: "Edit Ada Lovelace" }));
    expect(await screen.findByText(/couldn’t resolve this manager/i)).toBeInTheDocument();

    fireEvent.change(screen.getByRole("textbox", { name: "Name" }), { target: { value: "Ada Byron" } });
    fireEvent.click(screen.getByRole("button", { name: "Save changes" }));

    expect(await screen.findByText("Ada Byron")).toBeInTheDocument();
  });

  it("does not reuse picker state when another user is edited", async () => {
    const fetchMock = vi.fn((input: RequestInfo | URL) => {
      const path = requestPath(input);
      if (path === "/api/session") return Promise.resolve(jsonResponse(authenticatedSession));
      if (path === "/api/csrf") {
        return Promise.resolve(jsonResponse({
          parameterName: "_csrf",
          headerName: "X-XSRF-TOKEN",
          token: "csrf-value",
        }));
      }
      if (path === "/api/users/search") {
        return Promise.resolve(jsonResponse([{
          id: users[2].id,
          fullName: users[2].fullName,
          email: users[2].email,
          jobRoleId: users[2].jobRoleId,
          jobRoleName: "Admiral",
        }]));
      }
      return Promise.resolve(jsonResponse(users));
    });
    renderUsersWithFetch(fetchMock);
    const adaRow = (await screen.findByText("Ada Lovelace")).closest("tr");
    fireEvent.click(within(adaRow!).getByRole("button", { name: "Edit Ada Lovelace" }));
    fireEvent.change(screen.getByRole("combobox", { name: "Manager name" }), { target: { value: "Gra" } });
    fireEvent.click(await screen.findByRole("option", { name: /Grace Hopper/ }));
    fireEvent.click(screen.getByRole("button", { name: "Cancel" }));
    await waitFor(() => expect(screen.queryByRole("dialog", { name: "Edit user" })).toBeNull());

    fireEvent.click(screen.getByRole("button", { name: "Edit Zoe Zebra" }));

    const dialog = screen.getByRole("dialog", { name: "Edit user" });
    expect(within(dialog).getByRole("combobox", { name: "Manager name" })).toHaveValue("");
    expect(within(dialog).queryByText("grace@example.com")).toBeNull();
  });

  it("saves edited user details and refreshes the table row", async () => {
    const teamId = "018f09e0-7c21-7a12-9c4e-1f41d80e1480";
    const usersWithTeam = users.map((user, index) => index === 1 ? { ...user, teamId } : user);
    const updatedUser: User = {
      ...usersWithTeam[1],
      fullName: "Ada Byron",
      email: "zoe@example.com",
      managerId: users[2].id,
      jobRoleId: "role-principal",
      roles: ["USER", "ADMIN"],
    };
    let storedUsers = usersWithTeam;
    const fetchMock = vi.fn((input: RequestInfo | URL, init?: RequestInit) => {
      const path = requestPath(input);
      if (path === "/api/session") return Promise.resolve(jsonResponse(authenticatedSession));
      if (path === "/api/csrf") {
        return Promise.resolve(jsonResponse({
          parameterName: "_csrf",
          headerName: "X-XSRF-TOKEN",
          token: "csrf-value",
        }));
      }
      if (path === "/api/users/search") {
        return Promise.resolve(jsonResponse([{
          id: users[2].id,
          fullName: users[2].fullName,
          email: users[2].email,
          jobRoleId: users[2].jobRoleId,
          jobRoleName: "Admiral",
        }]));
      }
      if (path === `/api/users/${users[1].id}`) {
        const request = input instanceof Request ? input : new Request(input, init);
        expect(request.method).toBe("PUT");
        expect(request.headers.get("X-XSRF-TOKEN")).toBe("csrf-value");
        return request.json().then((body) => {
          expect(body).toEqual({
            fullName: "Ada Byron",
            email: "zoe@example.com",
            managerId: users[2].id,
            teamId,
            jobRoleId: "role-principal",
            supplierName: "External Partners Ltd",
            roles: ["USER", "ADMIN"],
          });
          storedUsers = storedUsers.map((user) => user.id === updatedUser.id ? updatedUser : user);
          return jsonResponse(updatedUser);
        });
      }
      return Promise.resolve(jsonResponse(storedUsers));
    });
    renderUsersWithFetch(fetchMock);
    const adaRow = (await screen.findByText("Ada Lovelace")).closest("tr");
    fireEvent.click(within(adaRow!).getByRole("button", { name: "Edit Ada Lovelace" }));

    fireEvent.change(screen.getByRole("textbox", { name: "Name" }), { target: { value: "Ada Byron" } });
    fireEvent.change(screen.getByRole("textbox", { name: "Email" }), { target: { value: "ada@example.com" } });
    fireEvent.change(screen.getByRole("combobox", { name: "Manager name" }), { target: { value: "Gra" } });
    fireEvent.click(await screen.findByRole("option", { name: /Grace Hopper/ }));
    const jobRoleInput = screen.getByRole("combobox", { name: "Job role" });
    fireEvent.focus(jobRoleInput);
    fireEvent.change(jobRoleInput, { target: { value: "Principal" } });
    fireEvent.click(await screen.findByRole("option", { name: "Principal Engineer" }));
    fireEvent.click(screen.getByRole("checkbox", { name: "ADMIN" }));
    fireEvent.click(screen.getByRole("button", { name: "Save changes" }));

    expect(await screen.findByText("Ada Byron")).toBeInTheDocument();
    await waitFor(() => expect(screen.queryByRole("dialog", { name: "Edit user" })).toBeNull());
  });

  it("keeps the dialog open and reports a safe error when saving fails", async () => {
    const fetchMock = vi.fn((input: RequestInfo | URL) => {
      const path = requestPath(input);
      if (path === "/api/session") return Promise.resolve(jsonResponse(authenticatedSession));
      if (path === "/api/csrf") {
        return Promise.resolve(jsonResponse({
          parameterName: "_csrf",
          headerName: "X-XSRF-TOKEN",
          token: "csrf-value",
        }));
      }
      if (path === "/api/teams") return Promise.resolve(jsonResponse([]));
      if (path.startsWith("/api/users/")) return Promise.resolve(jsonResponse({ message: "Database detail" }, 500));
      return Promise.resolve(jsonResponse(users));
    });
    renderUsersWithFetch(fetchMock);
    const adaRow = (await screen.findByText("Ada Lovelace")).closest("tr");
    fireEvent.click(within(adaRow!).getByRole("button", { name: "Edit Ada Lovelace" }));
    fireEvent.click(screen.getByRole("button", { name: "Save changes" }));

    expect(await screen.findByRole("alert")).toHaveTextContent("We couldn’t save this user. Please try again.");
    expect(screen.getByRole("dialog", { name: "Edit user" })).toBeInTheDocument();
    expect(screen.queryByText("Database detail")).toBeNull();
    await waitFor(() => expect(screen.getByRole("button", { name: "Save changes" })).toBeEnabled());
  });
});
