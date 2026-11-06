import { screen, within } from "@testing-library/react";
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
    { userId: ids.root, fullName: "Ada Lovelace" },
    { userId: ids.person, fullName: "Grace Hopper" },
    { userId: "00000000-0000-4000-8000-000000000007", fullName: "Katherine Johnson" },
  ],
  peopleWithoutTeams: [
    { userId: ids.root, fullName: "Ada Lovelace" },
    { userId: ids.person, fullName: "Grace Hopper" },
  ],
  incompleteProfiles: [],
  onePersonTeams: [
    { teamId: ids.team, teamName: "Research" },
    { teamId: ids.otherTeam, teamName: "Security" },
  ],
  similarJobRoles: [{
    firstRoleId: ids.firstRole,
    firstRoleName: "Software Engineer",
    secondRoleId: ids.secondRole,
    secondRoleName: "Software Enginer",
  }],
  wideManagerSpans: [{ userId: ids.root, fullName: "Ada Lovelace", directReportCount: 11 }],
};

function renderAttention(value = attention) {
  return renderWithTheme(
    <MemoryRouter>
      <OrganisationAttention attention={value} />
    </MemoryRouter>,
  );
}

describe("OrganisationAttention", () => {
  it("counts and orders non-empty categories rather than affected records", () => {
    renderAttention();

    const region = screen.getByRole("region", { name: "Needs attention" });
    expect(region).toHaveTextContent("5 areas may need attention");
    expect(within(region).getAllByRole("heading", { level: 3 }).map((heading) => heading.textContent))
      .toEqual([
        "Additional organisation roots",
        "People without teams",
        "One-person teams",
        "Suspiciously similar job roles",
        "Wide manager spans",
      ]);
  });

  it("uses the approved focused and filtered destinations for every result", () => {
    renderAttention();

    expect(screen.getByRole("link", { name: "Review organisation roots in org chart" }))
      .toHaveAttribute("href", "/org-chart");
    expect(screen.getByRole("link", { name: "Review 2 people without teams" }))
      .toHaveAttribute("href", "/users?healthFilter=without-team");
    expect(screen.getByRole("link", { name: "View Research team in org chart" }))
      .toHaveAttribute("href", `/org-chart?teamId=${ids.team}`);
    expect(screen.getByRole("link", { name: "View Security team in org chart" }))
      .toHaveAttribute("href", `/org-chart?teamId=${ids.otherTeam}`);
    expect(screen.getByRole("link", { name: "Review Software Engineer and Software Enginer job roles" }))
      .toHaveAttribute("href", "/job-roles");
    expect(screen.getByRole("link", { name: "View Ada Lovelace in org chart" }))
      .toHaveAttribute("href", `/org-chart?userId=${ids.root}`);
  });

  it("moves zero-count categories into healthy signals with their destination available when active", () => {
    renderAttention();

    const healthy = screen.getByRole("region", { name: "Healthy signals" });
    expect(healthy).toHaveTextContent("Everyone has a job role");
    expect(screen.queryByRole("link", { name: /incomplete profiles/i })).toBeNull();

    renderAttention({
      ...attention,
      incompleteProfiles: [{ userId: ids.person, fullName: "Grace Hopper" }],
    });
    expect(screen.getByRole("link", { name: "Review 1 incomplete profile" }))
      .toHaveAttribute("href", "/users?healthFilter=incomplete-profile");
  });

  it("uses advisory standalone link names and never labels matrix reporting unhealthy", () => {
    const { container } = renderAttention();
    const links = screen.getAllByRole("link");

    expect(container).toHaveTextContent(/may need attention/i);
    expect(container).not.toHaveTextContent(/matrix/i);
    expect(container).not.toHaveTextContent(/definitely|wrong structure/i);
    for (const link of links) {
      expect(link).toHaveAccessibleName();
      expect(link.tabIndex).toBe(0);
    }
  });
});
