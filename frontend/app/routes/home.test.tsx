import { screen } from "@testing-library/react";
import { MemoryRouter } from "react-router";
import { describe, expect, it, vi } from "vitest";

import { AuthBoundary } from "../auth/auth-boundary";
import { SessionProvider } from "../auth/session-context";
import { renderWithTheme } from "../test/render";
import HomeRoute from "./home";

describe("HomeRoute", () => {
  it("hides user management from a user without the admin role", async () => {
    const fetchMock = vi.fn((path: string) => Promise.resolve(new Response(JSON.stringify(
      path === "/api/session"
        ? {
            authenticated: true,
            user: {
              id: "d2fd8379-190a-4991-a413-0d3da20a2816",
              fullName: "Ada Lovelace",
              email: "ada@example.com",
              roles: ["USER"],
            },
          }
        : { parameterName: "_csrf", headerName: "X-XSRF-TOKEN", token: "csrf-value" },
    ))));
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

    await screen.findByText("Ada Lovelace");
    const banner = screen.getByRole("banner");
    expect(banner).toHaveTextContent("Simple Org Chart");
    expect(banner).toHaveTextContent("Foundation");

    const main = screen.getByRole("main");
    expect(main).toHaveTextContent("Organisation clarity");
    expect(
      screen.getByRole("heading", { level: 1, name: "See the shape of your team" }),
    ).toBeInTheDocument();
    expect(main).toHaveTextContent(
      "A practical home for people, reporting lines, and teams.",
    );
    expect(main).toHaveTextContent("People");
    expect(main).toHaveTextContent("Teams");
    expect(main).toHaveTextContent("Structure");
    expect(screen.queryByRole("link", { name: "Manage users" })).toBeNull();
    expect(screen.queryByRole("link", { name: "Manage teams" })).toBeNull();
    expect(screen.queryByRole("link", { name: "Manage job roles" })).toBeNull();
    expect(screen.getByRole("link", { name: "Org Chart" })).toHaveAttribute("href", "/org-chart");
    expect(screen.getByRole("link", { name: "Profile" })).toHaveAttribute("href", "/profile");
    expect(screen.getByRole("button", { name: "Log out" })).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /edit|add|delete/i })).toBeNull();
  });

  it("shows user and team management to an admin", async () => {
    vi.stubGlobal("fetch", vi.fn((path: string) => Promise.resolve(new Response(JSON.stringify(
      path === "/api/session"
        ? {
            authenticated: true,
            user: {
              id: "d2fd8379-190a-4991-a413-0d3da20a2816",
              fullName: "Ada Lovelace",
              email: "ada@example.com",
              roles: ["USER", "ADMIN"],
            },
          }
        : { parameterName: "_csrf", headerName: "X-XSRF-TOKEN", token: "csrf-value" },
    )))));

    renderWithTheme(
      <SessionProvider>
        <AuthBoundary>
          <MemoryRouter>
            <HomeRoute />
          </MemoryRouter>
        </AuthBoundary>
      </SessionProvider>,
    );

    expect(await screen.findByRole("link", { name: "Manage users" })).toHaveAttribute("href", "/users");
    expect(screen.getByRole("link", { name: "Profile" })).toHaveAttribute("href", "/profile");
    expect(screen.getByRole("link", { name: "Manage teams" })).toHaveAttribute("href", "/teams");
    expect(screen.getByRole("link", { name: "Manage job roles" })).toHaveAttribute("href", "/job-roles");
  });
});
