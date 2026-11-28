import { fireEvent, screen, waitFor, within } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";

import { renderWithTheme } from "../../test/render";
import type { OrganisationImportPreview, PersonRow } from "./model";
import { OrganisationPeopleReview } from "./organisation-people-review";

function person(
  sourceIndex: number,
  action: PersonRow["action"],
  fullName: string,
  overrides: Partial<PersonRow> = {},
): PersonRow {
  return {
    sourceIndex,
    location: `/people/${sourceIndex}`,
    action,
    values: {
      fullName,
      email: `${fullName.toLowerCase().replaceAll(" ", ".")}@example.com`,
      supplierName: "Acme",
      administrator: false,
    },
    overwriteFields: [],
    issues: [],
    ...overrides,
  };
}

const rows: PersonRow[] = [
  person(0, "CREATE", "Created person"),
  person(1, "REPLACE", "Replaced person", {
    overwriteFields: ["FULL_NAME", "SUPPLIER", "ADMINISTRATOR"],
    values: {
      fullName: "Replaced person",
      email: "replaced@example.com",
      supplierName: null,
      administrator: true,
    },
  }),
  person(2, "NO_CHANGES", "Unchanged person"),
  person(3, "SKIP", "Skipped person"),
  person(4, "INVALID", "Invalid person", {
    issues: [
      {
        code: "INVALID_EMAIL",
        location: "/people/4/email",
        message: "Enter a valid email address.",
      },
    ],
  }),
];

const preview: OrganisationImportPreview = {
  id: "018f1f4e-7b2a-7c00-8000-000000000002",
  etag: '"organisation-preview:people"',
  valid: false,
  stale: false,
  confirmable: false,
  confirmed: false,
  capturedOrganisationRevision: 7,
  currentOrganisationRevision: 7,
  issues: [
    {
      code: "ADMINISTRATOR_REQUIRED",
      location: null,
      message: "The proposed organisation must retain an administrator.",
    },
    {
      code: "INVALID_COLOUR",
      location: "/teams/1/colour",
      message: "A declared team colour is invalid.",
    },
  ],
  catalogues: {
    newTeams: [],
    recolouredTeams: [],
    reusedTeams: [],
    newJobRoles: [],
    reusedJobRoles: [],
  },
  positions: [],
  people: rows,
  summary: {
    declaredPositions: 0,
    createdPositions: 0,
    updatedPositions: 0,
    noChangePositions: 0,
    invalidPositions: 0,
    occupancyChanges: 0,
    vacantPositions: 4,
    declaredPeople: 5,
    declaredTeams: 0,
    declaredJobRoles: 0,
    createdPeople: 1,
    replacedPeople: 1,
    noChangePeople: 1,
    skippedPeople: 1,
    invalidPeople: 1,
    newTeams: 0,
    recolouredTeams: 0,
    reusedTeams: 0,
    newJobRoles: 0,
    reusedJobRoles: 0,
    proposedAdministratorCount: 0,
  },
};

describe("OrganisationPeopleReview", () => {
  it("shows one-based people, every textual status, person-only overwrite fields", async () => {
    renderWithTheme(
      <OrganisationPeopleReview
        busy={false}
        onBack={vi.fn()}
        onNext={vi.fn()}
        onReplaceJson={vi.fn()}
        preview={preview}
      />,
    );

    const table = screen.getByRole("table", { name: "People import review" });
    const created = within(table).getByText("Created person").closest("tr")!;
    expect(created).toHaveTextContent("Person 1");
    expect(created).toHaveTextContent("Create");
    const replaced = within(table).getByText("Replaced person").closest("tr")!;
    expect(replaced).toHaveTextContent("Replace");
    for (const value of ["Full name", "Supplier", "Administrator"]) {
      expect(within(replaced).getByText(value)).toBeInTheDocument();
    }
    for (const value of ["Yes"]) {
      expect(within(replaced).getByText(value)).toBeInTheDocument();
    }
    expect(
      within(within(table).getByText("Unchanged person").closest("tr")!).getByText("No changes"),
    ).toBeInTheDocument();
    expect(
      within(within(table).getByText("Skipped person").closest("tr")!).getByText("Skip"),
    ).toBeInTheDocument();
    const invalid = within(table).getByText("Invalid person").closest("tr")!;
    expect(within(invalid).getByText("Invalid")).toBeInTheDocument();
    expect(within(invalid).getByText("Enter a valid email address.")).toBeInTheDocument();
    expect(screen.queryByRole("columnheader", { name: "Team" })).not.toBeInTheDocument();
    expect(screen.getByText(/person fields only/i)).toBeInTheDocument();
    expect(screen.queryByRole("textbox")).not.toBeInTheDocument();
    expect(screen.queryByRole("checkbox")).not.toBeInTheDocument();
    await waitFor(() =>
      expect(screen.getByRole("heading", { name: "Review people" })).toHaveFocus(),
    );
  });

  it("filters to errors while keeping whole-organisation issues visible and announces the row count", () => {
    renderWithTheme(
      <OrganisationPeopleReview
        busy={false}
        onBack={vi.fn()}
        onNext={vi.fn()}
        onReplaceJson={vi.fn()}
        preview={preview}
      />,
    );

    expect(screen.getByRole("alert")).toHaveTextContent(
      "The proposed organisation must retain an administrator.",
    );
    expect(screen.getByRole("alert")).toHaveTextContent("A declared team colour is invalid.");
    expect(screen.getByText("5 of 5 people in this view.")).toHaveAttribute("aria-live", "polite");
    fireEvent.click(screen.getByRole("button", { name: "Errors only" }));
    expect(screen.getByText("1 of 5 people in this view.")).toBeInTheDocument();
    expect(screen.getByText("Invalid person")).toBeInTheDocument();
    expect(screen.queryByText("Created person")).not.toBeInTheDocument();
    expect(screen.getByRole("alert")).toHaveTextContent(
      "The proposed organisation must retain an administrator.",
    );
    expect(screen.getByRole("alert")).toHaveTextContent("A declared team colour is invalid.");
    fireEvent.click(screen.getByRole("button", { name: "All" }));
    expect(screen.getByText("Created person")).toBeInTheDocument();
  });

  it("provides read-only review transitions and locks them while a mutation is active", () => {
    const onBack = vi.fn();
    const onNext = vi.fn();
    const onReplaceJson = vi.fn();
    const page = renderWithTheme(
      <OrganisationPeopleReview
        busy={false}
        onBack={onBack}
        onNext={onNext}
        onReplaceJson={onReplaceJson}
        preview={{ ...preview, valid: true, confirmable: true }}
      />,
    );

    fireEvent.click(screen.getByRole("button", { name: "Back" }));
    fireEvent.click(screen.getByRole("button", { name: "Replace JSON" }));
    fireEvent.click(screen.getByRole("button", { name: "Continue to positions" }));
    expect(onBack).toHaveBeenCalledOnce();
    expect(onReplaceJson).toHaveBeenCalledOnce();
    expect(onNext).toHaveBeenCalledOnce();

    page.rerender(
      <OrganisationPeopleReview
        busy
        onBack={onBack}
        onNext={onNext}
        onReplaceJson={onReplaceJson}
        preview={{ ...preview, valid: true, confirmable: true }}
      />,
    );
    for (const button of screen.getAllByRole("button")) expect(button).toBeDisabled();
  });
});
