import { fireEvent, screen, within } from "@testing-library/react";
import { MemoryRouter } from "react-router";
import { describe, expect, it } from "vitest";

import { renderWithTheme } from "../../test/render";
import type { OrganisationHealthAttention } from "./model";
import { OrganisationAttention } from "./organisation-attention";

const ids = {
  root: "00000000-0000-4000-8000-000000000001",
  person: "00000000-0000-4000-8000-000000000002",
  team: "00000000-0000-4000-8000-000000000003",
  otherTeam: "00000000-0000-4000-8000-000000000004",
  firstRole: "00000000-0000-4000-8000-000000000005",
  secondRole: "00000000-0000-4000-8000-000000000006",
};

const attention: OrganisationHealthAttention = {
  additionalRootCount: 2,
  rootCandidates: [
    {
      positionId: ids.root,
      jobRoleName: "Director",
      occupantFullName: "Ada Lovelace",
      vacant: false,
    },
    {
      positionId: ids.person,
      jobRoleName: "Lead",
      occupantFullName: "Grace Hopper",
      vacant: false,
    },
    {
      positionId: "00000000-0000-4000-8000-000000000007",
      jobRoleName: "Researcher",
      occupantFullName: null,
      vacant: true,
    },
  ],
  positionsWithoutTeams: [
    {
      positionId: ids.root,
      jobRoleName: "Director",
      occupantFullName: "Ada Lovelace",
      vacant: false,
    },
    {
      positionId: ids.person,
      jobRoleName: "Lead",
      occupantFullName: "Grace Hopper",
      vacant: false,
    },
  ],
  incompleteProfiles: [],
  onePersonTeams: [
    { teamId: ids.team, teamName: "Research" },
    { teamId: ids.otherTeam, teamName: "Security" },
  ],
  similarJobRoles: [
    {
      firstRoleId: ids.firstRole,
      firstRoleName: "Software Engineer",
      secondRoleId: ids.secondRole,
      secondRoleName: "Software Enginer",
    },
  ],
  vacantManagers: [
    {
      positionId: ids.secondRole,
      jobRoleName: "Manager",
      occupantFullName: null,
      vacant: true,
      directReportCount: 2,
    },
  ],
  wideManagerSpans: [
    {
      positionId: ids.root,
      jobRoleName: "Director",
      occupantFullName: "Ada Lovelace",
      vacant: false,
      directReportCount: 11,
    },
  ],
};

function renderAttention(value = attention) {
  return renderWithTheme(
    <MemoryRouter>
      <OrganisationAttention attention={value} />
    </MemoryRouter>,
  );
}

describe("OrganisationAttention", () => {
  it("shows warning-styled cards without an introductory attention heading", () => {
    renderAttention();

    const region = screen.getByRole("region", { name: "Needs attention" });
    const headings = within(region).getAllByRole("heading", { level: 2 });

    expect(region).not.toHaveTextContent("Administrator attention");
    expect(region).not.toHaveTextContent("5 areas may need attention");
    expect(region).not.toHaveTextContent("These signals are advisory");
    expect(headings.map((heading) => heading.textContent)).toEqual([
      "Additional organisation roots",
      "Positions without teams",
      "One-person teams",
      "Suspiciously similar job roles",
      "Wide manager spans",
      "Vacant management positions",
    ]);
    for (const heading of headings) {
      const card = heading.closest("article");
      expect(card).not.toBeNull();
      expect(card).toHaveStyle({ backgroundColor: "rgb(255, 248, 214)" });
      expect(card?.firstElementChild).toHaveAttribute("data-testid", "attention-warning-icon");
    }
  });

  it("uses the approved focused and filtered destinations for every result", () => {
    renderAttention();

    expect(
      screen.getAllByRole("link", { name: "Edit Director — Ada Lovelace position" })[0],
    ).toHaveAttribute("href", `/positions?editPositionId=${ids.root}`);
    expect(screen.getByRole("link", { name: "Edit Researcher — Vacant position" })).toHaveAttribute(
      "href",
      "/positions?editPositionId=00000000-0000-4000-8000-000000000007",
    );
    expect(
      screen.getByRole("link", {
        name: "Edit Manager — Vacant position (2 direct-report positions)",
      }),
    ).toHaveAttribute("href", `/positions?editPositionId=${ids.secondRole}`);
    expect(screen.getByRole("link", { name: "View Research team in org chart" })).toHaveAttribute(
      "href",
      `/org-chart?teamId=${ids.team}`,
    );
    expect(screen.getByRole("link", { name: "View Security team in org chart" })).toHaveAttribute(
      "href",
      `/org-chart?teamId=${ids.otherTeam}`,
    );
    expect(
      screen.getByRole("link", { name: "Review Software Engineer and Software Enginer job roles" }),
    ).toHaveAttribute("href", "/job-roles");
    expect(
      screen.getByRole("link", {
        name: "Edit Director — Ada Lovelace position (11 direct-report positions)",
      }),
    ).toHaveAttribute("href", `/positions?editPositionId=${ids.root}`);
  });

  it("moves zero-count categories into healthy signals with their destination available when active", () => {
    renderAttention();

    const healthy = screen.getByRole("region", { name: "Healthy signals" });
    const toggle = within(healthy).getByRole("button", { name: "Healthy signals" });

    expect(toggle).toHaveAttribute("aria-expanded", "false");
    expect(within(healthy).getByText(/Everyone has completed their profile/)).not.toBeVisible();

    fireEvent.click(toggle);

    expect(toggle).toHaveAttribute("aria-expanded", "true");
    expect(within(healthy).getByText(/Everyone has completed their profile/)).toBeVisible();
    expect(screen.queryByRole("link", { name: /incomplete profiles/i })).toBeNull();

    renderAttention({
      ...attention,
      incompleteProfiles: [{ userId: ids.person, fullName: "Grace Hopper" }],
    });
    expect(screen.getByRole("link", { name: "Review 1 incomplete profile" })).toHaveAttribute(
      "href",
      "/users?healthFilter=incomplete-profile",
    );
  });

  it("uses standalone link names and never labels matrix reporting unhealthy", () => {
    const { container } = renderAttention();
    const links = screen.getAllByRole("link");

    expect(container).not.toHaveTextContent(/matrix/i);
    expect(container).not.toHaveTextContent(/definitely|wrong structure/i);
    for (const link of links) {
      expect(link).toHaveAccessibleName();
      expect(link.tabIndex).toBe(0);
    }
  });
});
