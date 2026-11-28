import { screen, within } from "@testing-library/react";
import { MemoryRouter } from "react-router";
import { describe, expect, it } from "vitest";

import { renderWithTheme } from "../../test/render";
import type { OrganisationHealthOverview } from "./model";
import { OrganisationOverview } from "./organisation-overview";

const overview: OrganisationHealthOverview = {
  totalPeople: 18,
  totalPositions: 21,
  occupiedPositions: 18,
  vacantPositions: 3,
  vacancyRate: 14.3,
  contractorCount: 4,
  totalTeams: 3,
  teamSizes: [
    {
      teamId: "00000000-0000-4000-8000-000000000001",
      teamName: "Platform & Reliability",
      colour: "#123abc",
      memberCount: 9,
    },
    {
      teamId: "00000000-0000-4000-8000-000000000002",
      teamName: "Design",
      colour: "#abcdef",
      memberCount: 5,
    },
    {
      teamId: "00000000-0000-4000-8000-000000000003",
      teamName: "Research",
      colour: "#654321",
      memberCount: 0,
    },
  ],
  structure: {
    managerCount: 5,
    averageManagerSpan: 2.666,
    maximumManagerSpan: 7,
    averageReportingDepth: 1.444,
    maximumReportingDepth: 4,
  },
};

function renderOverview(value = overview) {
  return renderWithTheme(
    <MemoryRouter>
      <OrganisationOverview overview={value} />
    </MemoryRouter>,
  );
}

describe("OrganisationOverview", () => {
  it("displays vacancy and exact server averages without client rounding", () => {
    const { container } = renderOverview();
    expect(screen.getByText("Vacant positions").parentElement).toHaveTextContent(
      "3Vacant positions",
    );
    expect(screen.getByText("Vacancy rate").parentElement).toHaveTextContent("14.3%Vacancy rate");
    expect(container).toHaveTextContent("Average position manager span2.666");
  });

  it("shows headline totals and complete structure metrics", () => {
    const { container } = renderOverview();
    const totals = within(container.querySelector("[data-overview-grid]") as HTMLElement);

    expect(totals.getByText("People").parentElement).toHaveTextContent("18People");
    expect(totals.getByText("Teams").parentElement).toHaveTextContent("3Teams");
    expect(totals.getByText("Contractors").parentElement).toHaveTextContent("4Contractors");

    const structure = screen.getByRole("region", { name: "Organisation structure" });
    expect(structure).toHaveTextContent("Management positions5");
    expect(structure).toHaveTextContent("Average position manager span2.666");
    expect(structure).toHaveTextContent("Maximum position manager span7");
    expect(structure).toHaveTextContent("Average position reporting depth1.444");
    expect(structure).toHaveTextContent("Maximum position reporting depth4");
  });

  it("keeps an all-vacant organisation distinct from an empty organisation", () => {
    renderOverview({
      ...overview,
      totalPeople: 0,
      occupiedPositions: 0,
      totalPositions: 3,
      vacantPositions: 3,
      vacancyRate: 100,
    });
    expect(screen.queryByText("Your organisation is ready to grow")).toBeNull();
    expect(screen.getByText("Vacancy rate").parentElement).toHaveTextContent("100%");
  });

  it("renders every team as a labelled focused-chart link in API order", () => {
    renderOverview();

    const teamRegion = screen.getByRole("region", { name: "Team sizes" });
    const links = within(teamRegion).getAllByRole("link");
    expect(links.map((link) => link.textContent)).toEqual([
      expect.stringContaining("Platform & Reliability9 peopleColour #123abc"),
      expect.stringContaining("Design5 peopleColour #abcdef"),
      expect.stringContaining("Research0 peopleColour #654321"),
    ]);
    expect(links[0]).toHaveAttribute(
      "href",
      "/org-chart?teamId=00000000-0000-4000-8000-000000000001",
    );
    expect(links[1]).toHaveAttribute(
      "href",
      "/org-chart?teamId=00000000-0000-4000-8000-000000000002",
    );
    expect(within(teamRegion).getByText("9 people")).toBeInTheDocument();
    expect(within(teamRegion).getByText("5 people")).toBeInTheDocument();
    expect(within(teamRegion).getByText("0 people")).toBeInTheDocument();
  });

  it("does not add page-level chart or profile actions after the overview", () => {
    renderOverview();

    expect(screen.queryByRole("link", { name: "View org chart" })).toBeNull();
    expect(screen.queryByRole("link", { name: "Edit my profile" })).toBeNull();
  });

  it("shows a calm finite getting-started state for an empty organisation", () => {
    const empty: OrganisationHealthOverview = {
      totalPeople: 0,
      totalPositions: 0,
      occupiedPositions: 0,
      vacantPositions: 0,
      vacancyRate: 0,
      contractorCount: 0,
      totalTeams: 0,
      teamSizes: [],
      structure: {
        managerCount: 0,
        averageManagerSpan: 0,
        maximumManagerSpan: 0,
        averageReportingDepth: 0,
        maximumReportingDepth: 0,
      },
    };

    const { container } = renderOverview(empty);

    expect(
      screen.getByText("Organisation data will appear here as people and positions are added."),
    ).toBeInTheDocument();
    expect(container).not.toHaveTextContent("NaN");
    expect(container).not.toHaveTextContent("Infinity");
    expect(container).not.toHaveTextContent(/warning/i);
  });

  it("uses fluid layout primitives and keeps counts off configurable team colours", () => {
    const { container } = renderOverview();
    const teamRegion = screen.getByRole("region", { name: "Team sizes" });

    expect(
      container.querySelector("[data-overview-grid]")?.getAttribute("style") ?? "",
    ).not.toMatch(/width:\s*\d+px/);
    expect(within(teamRegion).getAllByTestId("team-size-bar")).toHaveLength(3);
    expect(
      within(teamRegion)
        .getAllByTestId("team-size-bar")
        .map((bar) => bar.textContent),
    ).toEqual(["", "", ""]);
    expect(within(teamRegion).getByText("9 people").parentElement).not.toHaveAttribute(
      "data-testid",
      "team-size-bar",
    );
  });
});
