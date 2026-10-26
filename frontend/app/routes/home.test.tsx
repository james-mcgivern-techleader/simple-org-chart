import { screen, within } from "@testing-library/react";
import { MemoryRouter } from "react-router";
import { describe, expect, it, vi } from "vitest";

import { AuthBoundary } from "../auth/auth-boundary";
import { SessionProvider } from "../auth/session-context";
import { renderWithTheme } from "../test/render";
import HomeRoute from "./home";

describe("HomeRoute", () => {
  it("shows the core launchpad without administration to a non-admin", async () => {
    const fetchMock = vi.fn((path: string) => Promise.resolve(new Response(JSON.stringify(
      path === "/api/session"
        ? {
            authenticated: true,
            profileComplete: true,
            user: {
              id: "d2fd8379-190a-4991-a413-0d3da20a2816",
              fullName: "  Ada   Lovelace  ",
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
    expect(within(banner).queryByText("Foundation")).toBeNull();

    const main = screen.getByRole("main");
    expect(main).toHaveTextContent("Welcome back, Ada");
    expect(
      screen.getByRole("heading", { level: 1, name: "What would you like to do?" }),
    ).toBeInTheDocument();
    const links = within(main).getAllByRole("link");
    expect(links.map((link) => link.textContent)).toEqual([
      expect.stringContaining("View org chart"),
      expect.stringContaining("Edit my profile"),
    ]);
    expect(links[0]).toHaveAttribute("href", "/org-chart");
    expect(links[1]).toHaveAttribute("href", "/profile");
    expect(screen.getByText("Explore people and reporting lines")).toHaveStyle({ color: "rgb(255, 255, 255)" });
    expect(within(main).queryByText("Administration")).toBeNull();
    expect(screen.queryByRole("link", { name: /Manage people/i })).toBeNull();
    expect(screen.queryByRole("link", { name: "Manage teams" })).toBeNull();
    expect(screen.queryByRole("link", { name: "Manage job roles" })).toBeNull();
    expect(within(main).queryByText("People")).toBeNull();
    expect(within(main).queryByText("Teams")).toBeNull();
    expect(within(main).queryByText("Structure")).toBeNull();
    expect(screen.getByRole("button", { name: "Log out" })).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /edit|add|delete/i })).toBeNull();
  });

  it("shows all launchpad destinations in order to an admin", async () => {
    vi.stubGlobal("fetch", vi.fn((path: string) => Promise.resolve(new Response(JSON.stringify(
      path === "/api/session"
        ? {
            authenticated: true,
            profileComplete: true,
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

    await screen.findByText("Administration");
    const links = within(screen.getByRole("main")).getAllByRole("link");
    expect(links.map((link) => link.textContent)).toEqual([
      expect.stringContaining("View org chart"),
      expect.stringContaining("Edit my profile"),
      expect.stringContaining("Manage people"),
      expect.stringContaining("Manage teams"),
      expect.stringContaining("Manage job roles"),
    ]);
    expect(links[0]).toHaveAttribute("href", "/org-chart");
    expect(links[1]).toHaveAttribute("href", "/profile");
    expect(screen.getByRole("link", { name: /Manage people/i })).toHaveAttribute("href", "/users");
    expect(screen.getByRole("link", { name: "Manage teams" })).toHaveAttribute("href", "/teams");
    expect(screen.getByRole("link", { name: "Manage job roles" })).toHaveAttribute("href", "/job-roles");
  });
});
