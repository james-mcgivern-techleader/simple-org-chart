import { fireEvent, screen, waitFor } from "@testing-library/react";
import { MemoryRouter } from "react-router";
import { afterEach, describe, expect, it, vi } from "vitest";

import { AuthBoundary } from "../../auth/auth-boundary";
import { REPORTING_CYCLE_MESSAGE } from "../../reporting-cycle";
import { SessionProvider } from "../../auth/session-context";
import { renderWithTheme } from "../../test/render";
import { ProfilePage } from "./profile-page";

const initialSession = {
  authenticated: true,
  profileComplete: true,
  user: {
    id: "018f09e0-7c21-7a12-9c4e-1f41d80e147b",
    fullName: "Before Name",
    email: "person@example.com",
    roles: ["USER"],
  },
};

const profile = {
  id: initialSession.user.id,
  fullName: initialSession.user.fullName,
  email: initialSession.user.email,
  managerId: null,
  teamId: null,
  jobRoleId: "role-1",
  supplierName: "External Partners Ltd",
  roles: ["USER"],
};

const jobRoles = [{ id: "role-1", name: "Engineer" }];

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

function deferred<T>(): { promise: Promise<T>; resolve: (value: T) => void } {
  let resolve!: (value: T) => void;
  const promise = new Promise<T>((nextResolve) => {
    resolve = nextResolve;
  });
  return { promise, resolve };
}

describe("ProfilePage", () => {
  afterEach(() => {
    vi.restoreAllMocks();
    vi.unstubAllGlobals();
  });

  it("loads the authenticated user's editable profile and read-only identity fields", async () => {
    vi.stubGlobal("fetch", vi.fn((input: RequestInfo | URL) => {
      const path = requestPath(input);
      if (path === "/api/session") return Promise.resolve(jsonResponse(initialSession));
      if (path === "/api/csrf") {
        return Promise.resolve(jsonResponse({
          parameterName: "_csrf",
          headerName: "X-XSRF-TOKEN",
          token: "csrf-value",
        }));
      }
      if (path === "/api/profile") return Promise.resolve(jsonResponse(profile));
      if (path === "/api/teams") return Promise.resolve(jsonResponse([]));
      if (path === "/api/job-roles") return Promise.resolve(jsonResponse(jobRoles));
      return Promise.resolve(jsonResponse({}, 404));
    }));

    renderProfile();

    expect(await screen.findByRole("heading", { level: 1, name: "Your profile" })).toBeInTheDocument();
    expect(await screen.findByRole("textbox", { name: "Full name" })).toHaveValue("Before Name");
    expect(screen.getByRole("textbox", { name: "Email" })).toHaveValue("person@example.com");
    expect(screen.getByRole("textbox", { name: "Email" })).toHaveAttribute("readonly");
    expect(screen.getByRole("textbox", { name: "Supplier name" })).toHaveValue("External Partners Ltd");
    expect(screen.getByRole("textbox", { name: "Supplier name" })).toHaveAttribute("maxlength", "200");
    expect(screen.getByRole("combobox", { name: "Manager name" })).toBeInTheDocument();
    expect(screen.getByRole("combobox", { name: "Team" })).toBeInTheDocument();
    expect(screen.getByRole("combobox", { name: "Job role" })).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Back to home" })).toHaveAttribute("href", "/");
  });

  it("starts profile and catalogue loads independently and keeps API picker order", async () => {
    const profileLoad = deferred<Response>();
    const teamsLoad = deferred<Response>();
    const jobRolesLoad = deferred<Response>();
    const fetchMock = vi.fn((input: RequestInfo | URL) => {
      const path = requestPath(input);
      if (path === "/api/session") return Promise.resolve(jsonResponse(initialSession));
      if (path === "/api/csrf") {
        return Promise.resolve(jsonResponse({
          parameterName: "_csrf",
          headerName: "X-XSRF-TOKEN",
          token: "csrf-value",
        }));
      }
      if (path === "/api/profile") return profileLoad.promise;
      if (path === "/api/teams") return teamsLoad.promise;
      if (path === "/api/job-roles") return jobRolesLoad.promise;
      return Promise.resolve(jsonResponse({}, 404));
    });
    vi.stubGlobal("fetch", fetchMock);
    renderProfile();

    await waitFor(() => {
      expect(fetchMock.mock.calls.some(([input]) => requestPath(input) === "/api/profile")).toBe(true);
      expect(fetchMock.mock.calls.some(([input]) => requestPath(input) === "/api/teams")).toBe(true);
      expect(fetchMock.mock.calls.some(([input]) => requestPath(input) === "/api/job-roles")).toBe(true);
    });

    profileLoad.resolve(jsonResponse({ ...profile, jobRoleId: "role-z" }));
    expect(await screen.findByRole("textbox", { name: "Full name" })).toHaveValue("Before Name");
    expect(screen.getByRole("button", { name: "Save profile" })).toBeDisabled();

    teamsLoad.resolve(jsonResponse([
      { id: "team-z", name: "Zulu", colour: "#ffffff", teamSize: 0 },
      { id: "team-a", name: "Alpha", colour: "#ffffff", teamSize: 0 },
    ]));
    jobRolesLoad.resolve(jsonResponse([
      { id: "role-z", name: "Zulu" },
      { id: "role-a", name: "Alpha" },
    ]));
    await waitFor(() => expect(screen.getByRole("button", { name: "Save profile" })).toBeEnabled());

    const team = screen.getByRole("combobox", { name: "Team" });
    fireEvent.keyDown(team, { key: "ArrowDown" });
    expect((await screen.findAllByRole("option")).map((option) => option.textContent))
      .toEqual(["Zulu", "Alpha"]);
    fireEvent.keyDown(team, { key: "Escape" });
    await waitFor(() => expect(screen.queryAllByRole("option")).toHaveLength(0));

    const jobRole = screen.getByRole("combobox", { name: "Job role" });
    fireEvent.keyDown(jobRole, { key: "ArrowDown" });
    expect((await screen.findAllByRole("option")).map((option) => option.textContent))
      .toEqual(["Zulu", "Alpha"]);
  });

  it("shows independent catalogue failures without hiding the loaded profile", async () => {
    vi.stubGlobal("fetch", vi.fn((input: RequestInfo | URL) => {
      const path = requestPath(input);
      if (path === "/api/session") return Promise.resolve(jsonResponse(initialSession));
      if (path === "/api/csrf") {
        return Promise.resolve(jsonResponse({
          parameterName: "_csrf",
          headerName: "X-XSRF-TOKEN",
          token: "csrf-value",
        }));
      }
      if (path === "/api/profile") return Promise.resolve(jsonResponse(profile));
      if (path === "/api/teams" || path === "/api/job-roles") {
        return Promise.resolve(jsonResponse({ message: "private detail" }, 500));
      }
      return Promise.resolve(jsonResponse({}, 404));
    }));

    renderProfile();

    expect(await screen.findByRole("textbox", { name: "Full name" })).toHaveValue("Before Name");
    expect(await screen.findByText("We couldn’t load teams. Please try again.")).toBeInTheDocument();
    expect(screen.getByText("We couldn’t load job roles. Please try again.")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Save profile" })).toBeDisabled();
  });

  it("blocks an unresolved profile role until a valid replacement is selected", async () => {
    const unresolvedProfile = {
      ...profile,
      managerId: "missing-manager",
      teamId: "missing-team",
      jobRoleId: "missing-role",
      supplierName: "External Partners Ltd",
    };
    const savedProfile = { ...unresolvedProfile, fullName: "After Name", jobRoleId: "role-1" };
    const fetchMock = vi.fn((input: RequestInfo | URL) => {
      const request = input instanceof Request
        ? input
        : new Request(new URL(input.toString(), window.location.href));
      const path = new URL(request.url, window.location.href).pathname;
      if (path === "/api/session") return Promise.resolve(jsonResponse(initialSession));
      if (path === "/api/csrf") {
        return Promise.resolve(jsonResponse({
          parameterName: "_csrf",
          headerName: "X-XSRF-TOKEN",
          token: "csrf-value",
        }));
      }
      if (path === "/api/profile" && request.method === "PUT") {
        return Promise.resolve(jsonResponse(savedProfile));
      }
      if (path === "/api/profile") return Promise.resolve(jsonResponse(unresolvedProfile));
      if (path === "/api/teams") return Promise.resolve(jsonResponse([]));
      if (path === "/api/job-roles") return Promise.resolve(jsonResponse(jobRoles));
      if (path === "/api/users/missing-manager") {
        return Promise.resolve(jsonResponse({ message: "private detail" }, 404));
      }
      return Promise.resolve(jsonResponse({}, 404));
    });
    vi.stubGlobal("fetch", fetchMock);
    renderProfile();

    expect(await screen.findByText(/existing manager will be kept/i)).toBeInTheDocument();
    expect(screen.getByText(/existing team will be kept/i)).toBeInTheDocument();
    expect(screen.getByText(/reload the page or contact an administrator/i)).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Save profile" })).toBeDisabled();
    const role = screen.getByRole("combobox", { name: "Job role" });
    fireEvent.focus(role);
    fireEvent.change(role, { target: { value: "Eng" } });
    fireEvent.click(await screen.findByRole("option", { name: "Engineer" }));
    fireEvent.change(screen.getByRole("textbox", { name: "Full name" }), {
      target: { value: "After Name" },
    });
    fireEvent.click(screen.getByRole("button", { name: "Save profile" }));
    await waitFor(() => expect(screen.getByRole("button", { name: "Save profile" })).toBeEnabled());
    expect(await screen.findByText("Your profile has been updated.")).toBeInTheDocument();

    const update = fetchMock.mock.calls
      .map(([input]) => input)
      .find((input) => input instanceof Request && requestPath(input) === "/api/profile" && input.method === "PUT");
    await expect((update as Request).clone().json()).resolves.toEqual({
      fullName: "After Name",
      managerId: "missing-manager",
      teamId: "missing-team",
      jobRoleId: "role-1",
      supplierName: "External Partners Ltd",
    });
    expect(fetchMock.mock.calls.filter(([input]) => requestPath(input) === "/api/users/missing-manager"))
      .toHaveLength(1);
  });

  it("submits only editable profile fields and refreshes the session name", async () => {
    let sessionLoads = 0;
    const fetchMock = vi.fn((input: RequestInfo | URL) => {
      const request = input instanceof Request
        ? input
        : new Request(new URL(input.toString(), window.location.href));
      const path = new URL(request.url, window.location.href).pathname;
      if (path === "/api/session") {
        sessionLoads += 1;
        return Promise.resolve(jsonResponse(sessionLoads === 1 ? initialSession : {
          ...initialSession,
          user: { ...initialSession.user, fullName: "After Name" },
        }));
      }
      if (path === "/api/csrf") {
        return Promise.resolve(jsonResponse({
          parameterName: "_csrf",
          headerName: "X-XSRF-TOKEN",
          token: "csrf-value",
        }));
      }
      if (path === "/api/profile" && request.method === "PUT") {
        return Promise.resolve(jsonResponse({ ...profile, fullName: "After Name" }));
      }
      if (path === "/api/profile") return Promise.resolve(jsonResponse(profile));
      if (path === "/api/teams") return Promise.resolve(jsonResponse([]));
      if (path === "/api/job-roles") return Promise.resolve(jsonResponse(jobRoles));
      return Promise.resolve(jsonResponse({}, 404));
    });
    vi.stubGlobal("fetch", fetchMock);
    renderProfile();

    const name = await screen.findByRole("textbox", { name: "Full name" });
    fireEvent.change(name, { target: { value: "After Name" } });
    fireEvent.click(screen.getByRole("button", { name: "Save profile" }));

    await waitFor(() => expect(screen.getByRole("banner")).toHaveTextContent("After Name"));
    expect(await screen.findByText("Your profile has been updated.")).toBeInTheDocument();

    const update = fetchMock.mock.calls
      .map(([input]) => input)
      .find((input) => input instanceof Request && requestPath(input) === "/api/profile" && input.method === "PUT");
    expect(update).toBeInstanceOf(Request);
    await expect((update as Request).clone().json()).resolves.toEqual({
      fullName: "After Name",
      managerId: null,
      teamId: null,
      jobRoleId: "role-1",
      supplierName: "External Partners Ltd",
    });
    expect((update as Request).headers.get("X-XSRF-TOKEN")).toBe("csrf-value");
  });

  it("clears a whitespace-only supplier name and shows the normalized response", async () => {
    const clearedProfile = { ...profile, supplierName: null };
    const fetchMock = vi.fn((input: RequestInfo | URL) => {
      const request = input instanceof Request
        ? input
        : new Request(new URL(input.toString(), window.location.href));
      const path = new URL(request.url, window.location.href).pathname;
      if (path === "/api/session") return Promise.resolve(jsonResponse(initialSession));
      if (path === "/api/csrf") {
        return Promise.resolve(jsonResponse({
          parameterName: "_csrf",
          headerName: "X-XSRF-TOKEN",
          token: "csrf-value",
        }));
      }
      if (path === "/api/profile" && request.method === "PUT") return Promise.resolve(jsonResponse(clearedProfile));
      if (path === "/api/profile") return Promise.resolve(jsonResponse(profile));
      if (path === "/api/teams") return Promise.resolve(jsonResponse([]));
      if (path === "/api/job-roles") return Promise.resolve(jsonResponse(jobRoles));
      return Promise.resolve(jsonResponse({}, 404));
    });
    vi.stubGlobal("fetch", fetchMock);
    renderProfile();

    const supplier = await screen.findByRole("textbox", { name: "Supplier name" });
    fireEvent.change(supplier, { target: { value: "   " } });
    fireEvent.click(screen.getByRole("button", { name: "Save profile" }));

    await waitFor(() => expect(screen.getByRole("button", { name: "Save profile" })).toBeEnabled());
    const update = fetchMock.mock.calls
      .map(([input]) => input)
      .find((input) => input instanceof Request && requestPath(input) === "/api/profile" && input.method === "PUT");
    await expect((update as Request).clone().json()).resolves.toEqual({
      fullName: "Before Name",
      managerId: null,
      teamId: null,
      jobRoleId: "role-1",
      supplierName: null,
    });
    expect(screen.getByRole("textbox", { name: "Supplier name" })).toHaveValue("");
  });

  it("keeps the form available and shows a safe error when saving fails", async () => {
    vi.stubGlobal("fetch", vi.fn((input: RequestInfo | URL) => {
      const request = input instanceof Request
        ? input
        : new Request(new URL(input.toString(), window.location.href));
      const path = new URL(request.url, window.location.href).pathname;
      if (path === "/api/session") return Promise.resolve(jsonResponse(initialSession));
      if (path === "/api/csrf") {
        return Promise.resolve(jsonResponse({
          parameterName: "_csrf",
          headerName: "X-XSRF-TOKEN",
          token: "csrf-value",
        }));
      }
      if (path === "/api/profile" && request.method === "PUT") {
        return Promise.resolve(jsonResponse({ message: "database detail" }, 500));
      }
      if (path === "/api/profile") return Promise.resolve(jsonResponse(profile));
      if (path === "/api/teams") return Promise.resolve(jsonResponse([]));
      if (path === "/api/job-roles") return Promise.resolve(jsonResponse(jobRoles));
      return Promise.resolve(jsonResponse({}, 404));
    }));
    renderProfile();

    fireEvent.click(await screen.findByRole("button", { name: "Save profile" }));

    expect(await screen.findByRole("alert")).toHaveTextContent(
      "We couldn’t save your profile. Please try again.",
    );
    expect(screen.getByRole("textbox", { name: "Full name" })).toHaveValue("Before Name");
  });

  it("shows a reporting-cycle save failure without refreshing the session or losing the draft", async () => {
    let sessionLoads = 0;
    vi.stubGlobal("fetch", vi.fn((input: RequestInfo | URL) => {
      const request = input instanceof Request
        ? input
        : new Request(new URL(input.toString(), window.location.href));
      const path = new URL(request.url, window.location.href).pathname;
      if (path === "/api/session") {
        sessionLoads += 1;
        return Promise.resolve(jsonResponse(initialSession));
      }
      if (path === "/api/csrf") {
        return Promise.resolve(jsonResponse({
          parameterName: "_csrf",
          headerName: "X-XSRF-TOKEN",
          token: "csrf-value",
        }));
      }
      if (path === "/api/profile" && request.method === "PUT") {
        return Promise.resolve(jsonResponse({ code: "REPORTING_CYCLE" }, 409));
      }
      if (path === "/api/profile") return Promise.resolve(jsonResponse(profile));
      if (path === "/api/teams") return Promise.resolve(jsonResponse([]));
      if (path === "/api/job-roles") return Promise.resolve(jsonResponse(jobRoles));
      return Promise.resolve(jsonResponse({}, 404));
    }));
    renderProfile();

    const name = await screen.findByRole("textbox", { name: "Full name" });
    fireEvent.change(name, { target: { value: "Draft Name" } });
    fireEvent.click(screen.getByRole("button", { name: "Save profile" }));

    expect(await screen.findByRole("alert")).toHaveTextContent(REPORTING_CYCLE_MESSAGE);
    expect(name).toHaveValue("Draft Name");
    expect(sessionLoads).toBe(1);
  });
});

function renderProfile(): void {
  renderWithTheme(
    <SessionProvider>
      <AuthBoundary>
        <MemoryRouter>
          <ProfilePage />
        </MemoryRouter>
      </AuthBoundary>
    </SessionProvider>,
  );
}
