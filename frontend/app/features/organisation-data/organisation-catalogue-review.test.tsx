import { fireEvent, screen, waitFor, within } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";

import { renderWithTheme } from "../../test/render";
import type { CatalogueRow, OrganisationImportPreview } from "./model";
import { OrganisationCatalogueReview } from "./organisation-catalogue-review";

function catalogueRow(
  overrides: Partial<CatalogueRow> & Pick<CatalogueRow, "sourceIndex" | "action" | "name">,
): CatalogueRow {
  return {
    location: `/teams/${overrides.sourceIndex}`,
    colour: null,
    currentColour: null,
    issues: [],
    ...overrides,
  };
}

const preview: OrganisationImportPreview = {
  id: "018f1f4e-7b2a-7c00-8000-000000000002",
  etag: '"organisation-preview:review"',
  valid: true,
  stale: false,
  confirmable: true,
  confirmed: false,
  capturedOrganisationRevision: 7,
  currentOrganisationRevision: 7,
  issues: [],
  catalogues: {
    newTeams: [
      catalogueRow({ sourceIndex: 0, action: "CREATE", name: "New team", colour: "#123456" }),
    ],
    recolouredTeams: [
      catalogueRow({
        sourceIndex: 1,
        action: "UPDATE",
        name: "Changed team",
        currentColour: "#abcdef",
        colour: "#fedcba",
      }),
    ],
    reusedTeams: [
      catalogueRow({
        sourceIndex: 2,
        action: "REUSE",
        name: "Existing team",
        currentColour: "#112233",
        colour: "#112233",
      }),
    ],
    newJobRoles: [
      catalogueRow({ sourceIndex: 0, location: "/jobRoles/0", action: "CREATE", name: "New role" }),
    ],
    reusedJobRoles: [
      catalogueRow({
        sourceIndex: 1,
        location: "/jobRoles/1",
        action: "REUSE",
        name: "Existing role",
      }),
    ],
  },
  positions: [],
  people: [],
  summary: {
    declaredPositions: 0,
    createdPositions: 0,
    updatedPositions: 0,
    noChangePositions: 0,
    invalidPositions: 0,
    occupancyChanges: 0,
    vacantPositions: 4,
    declaredPeople: 0,
    declaredTeams: 3,
    declaredJobRoles: 2,
    createdPeople: 0,
    replacedPeople: 0,
    noChangePeople: 0,
    skippedPeople: 0,
    invalidPeople: 0,
    newTeams: 1,
    recolouredTeams: 1,
    reusedTeams: 1,
    newJobRoles: 1,
    reusedJobRoles: 1,
    proposedAdministratorCount: 1,
  },
};

describe("OrganisationCatalogueReview", () => {
  it("shows every catalogue outcome with exact team colours and supplemental square swatches", async () => {
    renderWithTheme(
      <OrganisationCatalogueReview
        busy={false}
        onChangeColourDecisions={vi.fn()}
        onNext={vi.fn()}
        onReplaceJson={vi.fn()}
        preview={preview}
      />,
    );

    expect(screen.getByRole("heading", { name: "Review catalogues" })).toBeInTheDocument();
    const teams = screen.getByRole("table", { name: "Team catalogue review" });
    expect(within(teams).getByText("New team").closest("tr")).toHaveTextContent("New#123456");
    const changed = within(teams).getByText("Changed team").closest("tr")!;
    expect(changed).toHaveTextContent("Recoloured");
    expect(changed).toHaveTextContent("Before #abcdef");
    expect(changed).toHaveTextContent("After #fedcba");
    const beforeSwatch = within(changed).getByTestId("team-colour-Changed team-before");
    const afterSwatch = within(changed).getByTestId("team-colour-Changed team-after");
    expect(beforeSwatch).toHaveStyle({ backgroundColor: "#abcdef" });
    expect(afterSwatch).toHaveStyle({ backgroundColor: "#fedcba" });
    expect(getComputedStyle(beforeSwatch).height).toBe(getComputedStyle(beforeSwatch).width);
    expect(getComputedStyle(afterSwatch).height).toBe(getComputedStyle(afterSwatch).width);
    expect(within(teams).getByText("Existing team").closest("tr")).toHaveTextContent(
      "Reused#112233",
    );

    const roles = screen.getByRole("table", { name: "Job role catalogue review" });
    expect(within(roles).getByText("New role").closest("tr")).toHaveTextContent("New");
    expect(within(roles).getByText("Existing role").closest("tr")).toHaveTextContent("Reused");
    expect(screen.queryByRole("textbox")).not.toBeInTheDocument();
    await waitFor(() =>
      expect(screen.getByRole("heading", { name: "Review catalogues" })).toHaveFocus(),
    );
  });

  it("offers server-workflow transitions and hides colour decisions when no recolour is shown", () => {
    const onChangeColourDecisions = vi.fn();
    const onNext = vi.fn();
    const onReplaceJson = vi.fn();
    const page = renderWithTheme(
      <OrganisationCatalogueReview
        busy={false}
        onChangeColourDecisions={onChangeColourDecisions}
        onNext={onNext}
        onReplaceJson={onReplaceJson}
        preview={preview}
      />,
    );

    fireEvent.click(screen.getByRole("button", { name: "Replace JSON" }));
    fireEvent.click(screen.getByRole("button", { name: "Change colour decisions" }));
    fireEvent.click(screen.getByRole("button", { name: "Next" }));
    expect(onReplaceJson).toHaveBeenCalledOnce();
    expect(onChangeColourDecisions).toHaveBeenCalledOnce();
    expect(onNext).toHaveBeenCalledOnce();

    page.rerender(
      <OrganisationCatalogueReview
        busy={false}
        onChangeColourDecisions={onChangeColourDecisions}
        onNext={onNext}
        onReplaceJson={onReplaceJson}
        preview={{ ...preview, catalogues: { ...preview.catalogues, recolouredTeams: [] } }}
      />,
    );
    expect(screen.getByRole("button", { name: "Change colour decisions" })).toBeInTheDocument();

    page.rerender(
      <OrganisationCatalogueReview
        busy={false}
        onChangeColourDecisions={onChangeColourDecisions}
        onNext={onNext}
        onReplaceJson={onReplaceJson}
        preview={{
          ...preview,
          catalogues: { ...preview.catalogues, recolouredTeams: [], reusedTeams: [] },
        }}
      />,
    );
    expect(
      screen.queryByRole("button", { name: "Change colour decisions" }),
    ).not.toBeInTheDocument();
  });
});
