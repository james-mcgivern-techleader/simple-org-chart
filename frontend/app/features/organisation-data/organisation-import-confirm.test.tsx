import { fireEvent, screen, waitFor } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";

import { renderWithTheme } from "../../test/render";
import { preview } from "./fixtures";
import type { OrganisationImportPreview } from "./model";
import { OrganisationImportConfirm } from "./organisation-import-confirm";

const complete: OrganisationImportPreview = {
  ...preview,
  people: [
    { ...preview.people[0], values: { ...preview.people[0].values, administrator: false } },
    {
      ...preview.people[0],
      sourceIndex: 1,
      action: "REPLACE" as const,
      values: { ...preview.people[0].values, administrator: true },
      overwriteFields: ["FULL_NAME", "ADMINISTRATOR"],
    },
  ],
  summary: {
    declaredPositions: 9,
    createdPositions: 2,
    updatedPositions: 3,
    noChangePositions: 4,
    invalidPositions: 0,
    occupancyChanges: 3,
    vacantPositions: 8,
    declaredPeople: 15,
    declaredTeams: 8,
    declaredJobRoles: 6,
    createdPeople: 2,
    replacedPeople: 3,
    noChangePeople: 4,
    skippedPeople: 5,
    invalidPeople: 1,
    newTeams: 2,
    recolouredTeams: 1,
    reusedTeams: 5,
    newJobRoles: 2,
    reusedJobRoles: 4,
    proposedAdministratorCount: 7,
  },
};

describe("OrganisationImportConfirm", () => {
  it("shows every summary count, overwrite and administrator warnings, and focuses its heading", async () => {
    renderWithTheme(
      <OrganisationImportConfirm
        busy={false}
        onBack={vi.fn()}
        onConfirm={vi.fn()}
        preview={complete}
      />,
    );

    for (const [label, count] of [
      ["Declared positions", 9],
      ["Positions to create", 2],
      ["Positions to update", 3],
      ["Positions with no changes", 4],
      ["Invalid positions", 0],
      ["Occupancy changes", 3],
      ["Vacant positions after import", 8],
      ["Declared people", 15],
      ["Declared teams", 8],
      ["Declared job roles", 6],
      ["People to create", 2],
      ["People to replace", 3],
      ["People with no changes", 4],
      ["People to skip", 5],
      ["Invalid people", 1],
      ["New teams", 2],
      ["Recoloured teams", 1],
      ["Reused teams", 5],
      ["New job roles", 2],
      ["Reused job roles", 4],
      ["Administrators after import", 7],
    ] as const) {
      expect(screen.getByText(label).nextSibling).toHaveTextContent(String(count));
    }
    expect(
      screen.getByText(/3 existing people will have person fields overwritten/i),
    ).toBeInTheDocument();
    expect(screen.getByText(/1 person will receive administrator access/i)).toBeInTheDocument();
    await waitFor(() =>
      expect(screen.getByRole("heading", { name: "Confirm organisation import" })).toHaveFocus(),
    );
  });

  it("submits once and locks navigation and confirmation while busy", () => {
    const onBack = vi.fn();
    const onConfirm = vi.fn();
    const page = renderWithTheme(
      <OrganisationImportConfirm
        busy={false}
        onBack={onBack}
        onConfirm={onConfirm}
        preview={complete}
      />,
    );

    fireEvent.click(screen.getByRole("button", { name: "Import organisation data" }));
    expect(onConfirm).toHaveBeenCalledOnce();
    page.rerender(
      <OrganisationImportConfirm busy onBack={onBack} onConfirm={onConfirm} preview={complete} />,
    );
    expect(screen.getByRole("button", { name: "Import organisation data" })).toBeDisabled();
    expect(screen.getByRole("button", { name: "Back" })).toBeDisabled();
  });

  it.each([
    ["invalid", { valid: false, confirmable: false }],
    ["stale", { stale: true, confirmable: false }],
    ["not confirmable", { confirmable: false }],
    ["confirmed", { confirmed: true, confirmable: false }],
  ])("disables confirmation for a %s preview", (_name, state) => {
    renderWithTheme(
      <OrganisationImportConfirm
        busy={false}
        onBack={vi.fn()}
        onConfirm={vi.fn()}
        preview={{ ...complete, ...state }}
      />,
    );
    expect(screen.getByRole("button", { name: "Import organisation data" })).toBeDisabled();
  });
});

it("explains a complete no-op while retaining the exact final vacancy total", () => {
  renderWithTheme(
    <OrganisationImportConfirm
      busy={false}
      onBack={vi.fn()}
      onConfirm={vi.fn()}
      preview={{
        ...preview,
        summary: {
          ...preview.summary,
          createdPeople: 0,
          replacedPeople: 0,
          newTeams: 0,
          recolouredTeams: 0,
          newJobRoles: 0,
          createdPositions: 0,
          updatedPositions: 0,
        },
      }}
    />,
  );
  expect(screen.getByText(/no organisation changes are proposed/i)).toBeInTheDocument();
  expect(screen.getByText("Vacant positions after import").nextSibling).toHaveTextContent("4");
  expect(screen.getByRole("button", { name: "Import organisation data" })).toBeEnabled();
});
