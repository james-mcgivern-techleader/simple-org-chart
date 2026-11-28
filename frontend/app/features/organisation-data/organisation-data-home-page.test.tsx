import { screen, within } from "@testing-library/react";
import { MemoryRouter } from "react-router";
import { beforeEach, describe, expect, it, vi } from "vitest";

import { renderWithTheme } from "../../test/render";
import OrganisationDataRoute from "../../routes/organisation-data";

const useSession = vi.hoisted(() => vi.fn());

vi.mock("../../auth/session-context", () => ({ useSession }));
vi.mock("./organisation-data-page", () => ({
  OrganisationDataPage: () => <p>Existing JSON workflow</p>,
}));

const adminSession = {
  authenticated: true as const,
  profileComplete: true,
  user: {
    id: "admin-id",
    fullName: "Admin User",
    email: "admin@example.com",
    roles: ["USER", "ADMIN"],
  },
};

function renderRoute(): void {
  renderWithTheme(
    <MemoryRouter>
      <OrganisationDataRoute />
    </MemoryRouter>,
  );
}

describe("OrganisationDataHomePage", () => {
  beforeEach(() => {
    useSession.mockReturnValue({ session: adminSession });
  });

  it("shows CSV and JSON as prominent data choices", () => {
    renderRoute();

    expect(screen.getByRole("heading", { level: 1, name: "Data" })).toBeInTheDocument();
    const csv = screen.getByRole("link", { name: /Import people from CSV/i });
    const json = screen.getByRole("link", { name: /Import or export JSON/i });

    expect(csv).toHaveAttribute("href", "/organisation-data/csv");
    expect(json).toHaveAttribute("href", "/organisation-data/json");
    expect(
      within(csv).getByRole("heading", { level: 2, name: "Import people from CSV" }),
    ).toBeInTheDocument();
    expect(
      within(json).getByRole("heading", { level: 2, name: "Import or export JSON" }),
    ).toBeInTheDocument();
    expect(csv).toHaveStyle("display: flex; min-height: 224px");
    expect(json).toHaveStyle("display: flex; min-height: 224px");
  });

  it("protects the landing page for administrators", () => {
    useSession.mockReturnValue({
      session: { ...adminSession, user: { ...adminSession.user, roles: ["USER"] } },
    });

    renderRoute();

    expect(screen.getByRole("heading", { level: 1, name: "Access denied" })).toBeInTheDocument();
    expect(screen.queryByRole("link", { name: /Import people from CSV/i })).toBeNull();
    expect(screen.queryByRole("link", { name: /Import or export JSON/i })).toBeNull();
  });
});
