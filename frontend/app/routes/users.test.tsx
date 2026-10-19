import { fireEvent, screen, within } from "@testing-library/react";
import { MemoryRouter } from "react-router";
import { afterEach, describe, expect, it, vi } from "vitest";

import { AuthBoundary } from "../auth/auth-boundary";
import { SessionProvider } from "../auth/session-context";
import { renderWithTheme } from "../test/render";
import UsersRoute from "./users";

const authenticatedSession = {
  authenticated: true,
  user: {
    id: "018f09e0-7c21-7a12-9c4e-1f41d80e147b",
    fullName: "Root User",
    email: "root@example.com",
    roles: ["USER", "ADMIN"],
  },
};

const users = [
  {
    id: "018f09e0-7c21-7a12-9c4e-1f41d80e147c",
    fullName: "Zoe Zebra",
    email: "alpha@example.com",
    managerId: null,
    teamId: null,
    jobRole: null,
    roles: ["USER"],
  },
  {
    id: "018f09e0-7c21-7a12-9c4e-1f41d80e147d",
    fullName: "Ada Lovelace",
    email: "zoe@example.com",
    managerId: null,
    teamId: null,
    jobRole: "Engineer",
    roles: ["USER"],
  },
  {
    id: "018f09e0-7c21-7a12-9c4e-1f41d80e147e",
    fullName: "Grace Hopper",
    email: "grace@example.com",
    managerId: null,
    teamId: null,
    jobRole: "Admiral",
    roles: ["USER", "ADMIN"],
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

function renderUsers(userResponse: Response | Promise<Response>): void {
  vi.stubGlobal(
    "fetch",
    vi.fn((input: RequestInfo | URL) => {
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
      return Promise.resolve(userResponse);
    }),
  );

  renderWithTheme(
    <SessionProvider>
      <AuthBoundary>
        <MemoryRouter>
          <UsersRoute />
        </MemoryRouter>
      </AuthBoundary>
    </SessionProvider>,
  );
}

function renderedNames(): string[] {
  return screen.getAllByRole("row").slice(1).map((row) => (
    within(row).getAllByRole("cell")[0].textContent ?? ""
  ));
}

describe("UsersRoute", () => {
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
    expect(screen.queryByRole("button", { name: /create|edit|delete/i })).toBeNull();
  });

  it("shows progress while users are loading", async () => {
    renderUsers(new Promise(() => undefined));

    await screen.findByRole("heading", { level: 1, name: "Manage users" });
    expect(screen.getByRole("progressbar", { name: "Loading users" })).toBeInTheDocument();
  });

  it("sorts users by email when the email heading is selected", async () => {
    renderUsers(jsonResponse(users));
    await screen.findByText("Zoe Zebra");

    fireEvent.click(screen.getByRole("button", { name: /email/i }));

    expect(renderedNames()).toEqual(["Zoe Zebra", "Grace Hopper", "Ada Lovelace"]);
    expect(screen.getByRole("columnheader", { name: /email/i })).toHaveAttribute("aria-sort", "ascending");
  });

  it("sorts users by job role with missing roles last", async () => {
    renderUsers(jsonResponse(users));
    await screen.findByText("Zoe Zebra");

    fireEvent.click(screen.getByRole("button", { name: /job role/i }));

    expect(renderedNames()).toEqual(["Grace Hopper", "Ada Lovelace", "Zoe Zebra"]);
    expect(screen.getByRole("columnheader", { name: /job role/i })).toHaveAttribute("aria-sort", "ascending");
  });

  it("reverses the active sort when its heading is selected again", async () => {
    renderUsers(jsonResponse(users));
    await screen.findByText("Zoe Zebra");

    fireEvent.click(screen.getByRole("button", { name: /full name/i }));

    expect(renderedNames()).toEqual(["Zoe Zebra", "Grace Hopper", "Ada Lovelace"]);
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

  it("renders whitespace-only job roles as missing", async () => {
    renderUsers(jsonResponse([
      {
        ...users[0],
        jobRole: "   ",
      },
    ]));

    await screen.findByText("Zoe Zebra");
    expect(screen.getByRole("cell", { name: "—" })).toBeInTheDocument();
  });
});
