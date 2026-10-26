import { screen } from "@testing-library/react";
import { useEffect, type ReactElement } from "react";
import { MemoryRouter } from "react-router";
import { beforeEach, describe, expect, it, vi } from "vitest";

import { renderWithTheme } from "../test/render";
import { AdminOnly } from "./admin-only";

const useSession = vi.hoisted(() => vi.fn());

vi.mock("../auth/session-context", () => ({ useSession }));

const adminSession = {
  authenticated: true,
  profileComplete: true,
  user: {
    id: "admin-id",
    fullName: "Admin User",
    email: "admin@example.com",
    roles: ["USER", "ADMIN"],
  },
};

function renderAdminOnly(children: ReactElement, resourceName = "users"): void {
  renderWithTheme(
    <MemoryRouter>
      <AdminOnly resourceName={resourceName}>{children}</AdminOnly>
    </MemoryRouter>,
  );
}

describe("AdminOnly", () => {
  beforeEach(() => {
    useSession.mockReturnValue({ session: adminSession });
  });

  it("renders content for an authenticated administrator", () => {
    renderAdminOnly(<p>Admin content</p>);

    expect(screen.getByText("Admin content")).toBeInTheDocument();
    expect(screen.queryByRole("heading", { name: "Access denied" })).toBeNull();
  });

  it("shows access denied instead of content for an authenticated non-administrator", () => {
    useSession.mockReturnValue({
      session: { ...adminSession, user: { ...adminSession.user, roles: ["USER"] } },
    });

    renderAdminOnly(<p>Admin content</p>);

    expect(screen.getByRole("heading", { level: 1, name: "Access denied" })).toBeInTheDocument();
    expect(screen.queryByText("Admin content")).toBeNull();
  });

  it("does not mount child side effects for a denied user", () => {
    const childEffect = vi.fn();
    function SideEffectChild(): ReactElement {
      useEffect(childEffect, []);
      return <p>Feature content</p>;
    }
    useSession.mockReturnValue({
      session: { ...adminSession, user: { ...adminSession.user, roles: ["USER"] } },
    });

    renderAdminOnly(<SideEffectChild />);

    expect(childEffect).not.toHaveBeenCalled();
  });

  it("names the denied resource and links back home", () => {
    useSession.mockReturnValue({
      session: { ...adminSession, user: { ...adminSession.user, roles: ["USER"] } },
    });

    renderAdminOnly(<p>Admin content</p>, "job roles");

    expect(screen.getByText("You need the ADMIN role to manage job roles.")).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Back to home" })).toHaveAttribute("href", "/");
  });
});
