import { screen, within } from "@testing-library/react";
import { MemoryRouter } from "react-router";
import { describe, expect, it } from "vitest";

import { renderWithTheme } from "../test/render";
import { AppShell } from "./app-shell";

describe("AppShell", () => {
  it("keeps account controls without Foundation or USER labels", () => {
    renderWithTheme(
      <MemoryRouter>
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
    expect(screen.queryByRole("link", { name: "Profile" })).toBeNull();
    expect(screen.getByRole("button", { name: "Log out" })).toHaveAttribute("type", "submit");
    expect(banner.querySelector('input[name="_csrf"]')).toHaveAttribute("value", "csrf-value");
  });
});
