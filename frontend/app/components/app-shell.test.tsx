import { screen, within } from "@testing-library/react";
import { MemoryRouter } from "react-router";
import { describe, expect, it } from "vitest";

import { renderWithTheme } from "../test/render";
import { AppShell } from "./app-shell";

describe("AppShell", () => {
  it("shows administrator navigation and identifies the current view", () => {
    renderWithTheme(
      <MemoryRouter initialEntries={["/teams"]}>
        <AppShell
          user={{
            id: "d2fd8379-190a-4991-a413-0d3da20a2816",
            fullName: "Ada Lovelace",
            email: "ada@example.com",
            roles: ["USER", "ADMIN"],
          }}
          csrf={{
            parameterName: "_csrf",
            headerName: "X-XSRF-TOKEN",
            token: "csrf-value",
          }}
        >
          <p>Page content</p>
        </AppShell>
      </MemoryRouter>,
    );

    const banner = screen.getByRole("banner");
    expect(banner).toHaveTextContent("Simple Org Chart");
    expect(banner).toHaveTextContent("Ada Lovelace");
    expect(within(banner).queryByText("Foundation")).toBeNull();
    expect(within(banner).queryByText("USER")).toBeNull();
    expect(within(banner).getByText("ADMIN")).toBeInTheDocument();
    const navigation = within(banner).getByRole("navigation", { name: "Primary" });
    expect(within(navigation).getByRole("link", { name: "Org chart" })).toHaveAttribute("href", "/org-chart");
    expect(within(navigation).getByRole("link", { name: "Home" })).toHaveAttribute("href", "/");
    expect(within(navigation).getByRole("link", { name: "People" })).toHaveAttribute("href", "/users");
    expect(within(navigation).getByRole("link", { name: "Teams" })).toHaveAttribute("aria-current", "page");
    expect(within(navigation).getByRole("link", { name: "Job roles" })).toHaveAttribute("href", "/job-roles");
    expect(within(navigation).getByRole("link", { name: "Profile" })).toHaveAttribute("href", "/profile");
    expect(screen.getByRole("button", { name: "Log out" })).toHaveAttribute("type", "submit");
    expect(banner.querySelector('input[name="_csrf"]')).toHaveAttribute("value", "csrf-value");
  });

  it("keeps administrator destinations out of navigation for regular users", () => {
    renderWithTheme(
      <MemoryRouter initialEntries={["/org-chart"]}>
        <AppShell
          user={{
            id: "d2fd8379-190a-4991-a413-0d3da20a2816",
            fullName: "Ada Lovelace",
            email: "ada@example.com",
            roles: ["USER"],
          }}
          csrf={{
            parameterName: "_csrf",
            headerName: "X-XSRF-TOKEN",
            token: "csrf-value",
          }}
        >
          <p>Page content</p>
        </AppShell>
      </MemoryRouter>,
    );

    const navigation = screen.getByRole("navigation", { name: "Primary" });
    expect(within(navigation).getByRole("link", { name: "Org chart" })).toHaveAttribute("aria-current", "page");
    expect(within(navigation).getByRole("link", { name: "Profile" })).toBeInTheDocument();
    expect(within(navigation).queryByRole("link", { name: "People" })).toBeNull();
    expect(within(navigation).queryByRole("link", { name: "Teams" })).toBeNull();
    expect(within(navigation).queryByRole("link", { name: "Job roles" })).toBeNull();
  });

  it("identifies Home as the current view", () => {
    renderWithTheme(
      <MemoryRouter initialEntries={["/"]}>
        <AppShell
          user={{
            id: "d2fd8379-190a-4991-a413-0d3da20a2816",
            fullName: "Ada Lovelace",
            email: "ada@example.com",
            roles: ["USER"],
          }}
        >
          <p>Page content</p>
        </AppShell>
      </MemoryRouter>,
    );

    expect(screen.getByRole("link", { name: "Home" })).toHaveAttribute("aria-current", "page");
  });
});
