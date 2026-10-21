import { fireEvent, screen, waitFor } from "@testing-library/react";
import { MemoryRouter } from "react-router";
import { afterEach, describe, expect, it, vi } from "vitest";

import { AuthBoundary } from "../auth/auth-boundary";
import { SessionProvider } from "../auth/session-context";
import { renderWithTheme } from "../test/render";
import ProfileRoute from "./profile";

const initialSession = {
  authenticated: true,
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
  jobRoleId: null,
  roles: ["USER"],
};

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

describe("ProfileRoute", () => {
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
      if (path === "/api/job-roles") return Promise.resolve(jsonResponse([]));
      return Promise.resolve(jsonResponse({}, 404));
    }));

    renderProfile();

    expect(await screen.findByRole("heading", { level: 1, name: "Your profile" })).toBeInTheDocument();
    expect(await screen.findByRole("textbox", { name: "Full name" })).toHaveValue("Before Name");
    expect(screen.getByRole("textbox", { name: "Email" })).toHaveValue("person@example.com");
    expect(screen.getByRole("textbox", { name: "Email" })).toHaveAttribute("readonly");
    expect(screen.getByRole("combobox", { name: "Manager name" })).toBeInTheDocument();
    expect(screen.getByRole("combobox", { name: "Team" })).toBeInTheDocument();
    expect(screen.getByRole("combobox", { name: "Job role" })).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Back to home" })).toHaveAttribute("href", "/");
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
      if (path === "/api/job-roles") return Promise.resolve(jsonResponse([]));
      return Promise.resolve(jsonResponse({}, 404));
    });
    vi.stubGlobal("fetch", fetchMock);
    renderProfile();

    const name = await screen.findByRole("textbox", { name: "Full name" });
    fireEvent.change(name, { target: { value: "After Name" } });
    fireEvent.click(screen.getByRole("button", { name: "Save profile" }));

    expect(await screen.findByText("Your profile has been updated.")).toBeInTheDocument();
    await waitFor(() => expect(screen.getByRole("banner")).toHaveTextContent("After Name"));

    const update = fetchMock.mock.calls
      .map(([input]) => input)
      .find((input) => input instanceof Request && requestPath(input) === "/api/profile" && input.method === "PUT");
    expect(update).toBeInstanceOf(Request);
    await expect((update as Request).clone().json()).resolves.toEqual({
      fullName: "After Name",
      managerId: null,
      teamId: null,
      jobRoleId: null,
    });
    expect((update as Request).headers.get("X-XSRF-TOKEN")).toBe("csrf-value");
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
      if (path === "/api/job-roles") return Promise.resolve(jsonResponse([]));
      return Promise.resolve(jsonResponse({}, 404));
    }));
    renderProfile();

    fireEvent.click(await screen.findByRole("button", { name: "Save profile" }));

    expect(await screen.findByRole("alert")).toHaveTextContent(
      "We couldn’t save your profile. Please try again.",
    );
    expect(screen.getByRole("textbox", { name: "Full name" })).toHaveValue("Before Name");
  });
});

function renderProfile(): void {
  renderWithTheme(
    <SessionProvider>
      <AuthBoundary>
        <MemoryRouter>
          <ProfileRoute />
        </MemoryRouter>
      </AuthBoundary>
    </SessionProvider>,
  );
}
