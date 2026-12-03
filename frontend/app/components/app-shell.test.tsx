import { fireEvent, screen, within } from "@testing-library/react";
import { MemoryRouter } from "react-router";
import { afterEach, describe, expect, it } from "vitest";

import { renderWithTheme } from "../test/render";
import { AppShell } from "./app-shell";

afterEach(() => {
  delete window.__APP_CONFIG__;
});

describe("AppShell", () => {
  it("marks History current for administrators and hides it for regular users", () => {
    const user = {
      id: "d2fd8379-190a-4991-a413-0d3da20a2816",
      fullName: "Ada Lovelace",
      email: "ada@example.com",
      roles: ["USER", "ADMIN"] as ("USER" | "ADMIN")[],
    };
    const view = renderWithTheme(
      <MemoryRouter initialEntries={["/history"]}>
        <AppShell user={user}>History</AppShell>
      </MemoryRouter>,
    );
    expect(screen.getByRole("link", { name: "History" })).toHaveAttribute("aria-current", "page");
    view.rerender(
      <MemoryRouter initialEntries={["/history"]}>
        <AppShell user={{ ...user, roles: ["USER"] }}>History</AppShell>
      </MemoryRouter>,
    );
    expect(screen.queryByRole("link", { name: "History" })).not.toBeInTheDocument();
  });
  it("renders configured toolbar branding", () => {
    window.__APP_CONFIG__ = {
      branding: {
        title: "Acme People",
        iconUrl: "/branding/acme.svg",
        faviconUrl: "/branding/favicon.svg",
      },
    };

    renderWithTheme(
      <MemoryRouter>
        <AppShell>
          <p>Page content</p>
        </AppShell>
      </MemoryRouter>,
    );

    const brand = screen.getByRole("link", { name: "Acme People" });
    expect(brand).toHaveTextContent("Acme People");
    expect(brand.querySelector("img")).toHaveAttribute("src", "/branding/acme.svg");
    expect(brand.querySelector("img")).toHaveAttribute("alt", "");
  });

  it.each(["", "   "])("keeps the default mark when icon URL is blank: %j", (iconUrl) => {
    window.__APP_CONFIG__ = {
      branding: {
        title: "Acme People",
        iconUrl,
        faviconUrl: "/branding/favicon.svg",
      },
    };

    renderWithTheme(
      <MemoryRouter>
        <AppShell>
          <p>Page content</p>
        </AppShell>
      </MemoryRouter>,
    );

    const brand = screen.getByRole("link", { name: "Acme People" });
    const mark = brand.querySelector("img");
    expect(mark).toHaveAttribute("src", "/brand-mark.svg");
    expect(mark).toHaveAttribute("alt", "");
    expect(mark).toHaveStyle({ height: "28px", width: "28px" });
  });

  it("shows administrator navigation and identifies the current view", () => {
    renderWithTheme(
      <MemoryRouter initialEntries={["/organisation-data"]}>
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
    expect(within(navigation).getByRole("link", { name: "Org chart" })).toHaveAttribute(
      "href",
      "/org-chart",
    );
    expect(within(navigation).getByRole("link", { name: "Home" })).toHaveAttribute("href", "/");
    expect(within(navigation).getByRole("link", { name: "Directory" })).toHaveAttribute(
      "href",
      "/directory",
    );
    expect(within(navigation).getByRole("link", { name: "People" })).toHaveAttribute(
      "href",
      "/users",
    );
    expect(within(navigation).getByRole("link", { name: "Positions" })).toHaveAttribute(
      "href",
      "/positions",
    );
    expect(within(navigation).getByRole("link", { name: "Teams" })).toHaveAttribute(
      "href",
      "/teams",
    );
    expect(within(navigation).getByRole("link", { name: "Job roles" })).toHaveAttribute(
      "href",
      "/job-roles",
    );
    expect(within(navigation).getByRole("link", { name: "Data" })).toHaveAttribute(
      "aria-current",
      "page",
    );
    expect(within(navigation).queryByRole("link", { name: "Profile" })).toBeNull();
  });

  it.each(["/organisation-data/csv", "/organisation-data/json"])(
    "keeps Data current for the nested route %s",
    (path) => {
      renderWithTheme(
        <MemoryRouter initialEntries={[path]}>
          <AppShell
            user={{
              id: "d2fd8379-190a-4991-a413-0d3da20a2816",
              fullName: "Ada Lovelace",
              email: "ada@example.com",
              roles: ["USER", "ADMIN"],
            }}
          >
            <p>Page content</p>
          </AppShell>
        </MemoryRouter>,
      );

      expect(screen.getByRole("link", { name: "Data" })).toHaveAttribute("aria-current", "page");
      expect(screen.getByRole("link", { name: "People" })).not.toHaveAttribute("aria-current");
    },
  );

  it("puts profile and logout in the username menu", () => {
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

    const navigation = screen.getByRole("navigation", { name: "Primary" });
    expect(within(navigation).queryByRole("link", { name: "Profile" })).toBeNull();

    const accountTrigger = screen.getByRole("button", { name: "Ada Lovelace" });
    expect(accountTrigger).toHaveAttribute("aria-haspopup", "menu");
    expect(within(accountTrigger).getByText("▾")).toHaveAttribute("aria-hidden", "true");
    fireEvent.click(accountTrigger);

    const menu = screen.getByRole("menu", { name: "Ada Lovelace" });
    expect(within(menu).getByRole("menuitem", { name: "Profile" })).toHaveAttribute(
      "href",
      "/profile",
    );
    const logout = within(menu).getByRole("menuitem", { name: "Log out" });
    expect(logout).toHaveAttribute("type", "submit");
    expect(logout).toHaveAttribute("form", "app-shell-logout");

    const logoutForm = document.querySelector<HTMLFormElement>("#app-shell-logout");
    expect(logoutForm).toHaveAttribute("action", "/logout");
    expect(logoutForm).toHaveAttribute("method", "post");
    expect(logoutForm?.querySelector('input[name="_csrf"]')).toHaveAttribute("value", "csrf-value");
  });

  it("keeps the application menu full width and the page body centred", () => {
    renderWithTheme(
      <MemoryRouter initialEntries={["/"]}>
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

    const banner = screen.getByRole("banner");
    const toolbars = banner.querySelectorAll<HTMLElement>(".MuiToolbar-root");
    expect(toolbars).toHaveLength(1);
    expect(toolbars[0]).toContainElement(screen.getByRole("link", { name: "Simple Org Chart" }));
    expect(toolbars[0]).toContainElement(screen.getByRole("navigation", { name: "Primary" }));
    expect(toolbars[0]).toContainElement(screen.getByRole("button", { name: "Ada Lovelace" }));
    expect(toolbars[0]).toHaveStyle({ containerType: "inline-size", flexWrap: "nowrap" });
    expect(banner.querySelector(".MuiContainer-maxWidthLg")).toBeNull();

    const main = screen.getByRole("main");
    expect(main.querySelector(".MuiContainer-maxWidthLg")).toContainElement(
      screen.getByText("Page content"),
    );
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
    expect(within(navigation).getByRole("link", { name: "Org chart" })).toHaveAttribute(
      "aria-current",
      "page",
    );
    expect(within(navigation).getByRole("link", { name: "Directory" })).toHaveAttribute(
      "href",
      "/directory",
    );
    expect(within(navigation).queryByRole("link", { name: "Profile" })).toBeNull();
    expect(within(navigation).queryByRole("link", { name: "People" })).toBeNull();
    expect(within(navigation).queryByRole("link", { name: "Positions" })).toBeNull();
    expect(within(navigation).queryByRole("link", { name: "Teams" })).toBeNull();
    expect(within(navigation).queryByRole("link", { name: "Job roles" })).toBeNull();
    expect(within(navigation).queryByRole("link", { name: "Data" })).toBeNull();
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
    expect(screen.getByRole("navigation", { name: "Primary" })).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Ada Lovelace" })).toBeNull();
  });
});
