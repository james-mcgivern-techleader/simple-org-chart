import { screen } from "@testing-library/react";
import { MemoryRouter } from "react-router";
import { describe, expect, it } from "vitest";

import { renderWithTheme } from "../test/render";
import { AppShell } from "./app-shell";

describe("AppShell", () => {
  it("keeps account controls but omits profile navigation", () => {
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
    expect(banner).toHaveTextContent("USER");
    expect(banner).toHaveTextContent("ADMIN");
    expect(screen.queryByRole("link", { name: "Profile" })).toBeNull();
    expect(screen.getByRole("button", { name: "Log out" })).toHaveAttribute("type", "submit");
    expect(banner.querySelector('input[name="_csrf"]')).toHaveAttribute("value", "csrf-value");
  });
});
