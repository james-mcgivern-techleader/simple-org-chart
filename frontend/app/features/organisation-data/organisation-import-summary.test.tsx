import { fireEvent, screen, waitFor } from "@testing-library/react";
import { MemoryRouter } from "react-router";
import { describe, expect, it, vi } from "vitest";

import { renderWithTheme } from "../../test/render";
import { OrganisationImportSummary } from "./organisation-import-summary";

const result = {
  previewId: "018f1f4e-7b2a-7c00-8000-000000000002",
  createdPeople: 3,
  updatedPeople: 2,
  createdTeams: 1,
  recolouredTeams: 4,
  createdJobRoles: 2,
  createdPositions: 2,
  updatedPositions: 3,
  vacantPositions: 4,
  organisationRevision: 17,
};

describe("OrganisationImportSummary", () => {
  it("combines the committed receipt with captured no-change and skip counts", async () => {
    renderWithTheme(
      <MemoryRouter>
        <OrganisationImportSummary
          noChangePeople={5}
          onImportAnother={vi.fn()}
          result={result}
          skippedPeople={6}
        />
      </MemoryRouter>,
    );

    for (const [label, count] of [
      ["Positions created", 2],
      ["Positions updated", 3],
      ["Vacant positions after import", 4],
      ["People created", 3],
      ["People updated", 2],
      ["Teams created", 1],
      ["Teams recoloured", 4],
      ["Job roles created", 2],
      ["People with no changes", 5],
      ["People skipped", 6],
      ["Organisation revision", 17],
    ] as const) {
      expect(screen.getByText(label).nextSibling).toHaveTextContent(String(count));
    }
    expect(screen.getByRole("alert")).toHaveTextContent("applied atomically");
    await waitFor(() =>
      expect(screen.getByRole("heading", { name: "Organisation import complete" })).toHaveFocus(),
    );
  });

  it("links to every affected organisation view and starts another import", () => {
    const onImportAnother = vi.fn();
    renderWithTheme(
      <MemoryRouter>
        <OrganisationImportSummary
          noChangePeople={0}
          onImportAnother={onImportAnother}
          result={result}
          skippedPeople={0}
        />
      </MemoryRouter>,
    );

    expect(screen.getByRole("link", { name: "View org chart" })).toHaveAttribute(
      "href",
      "/org-chart",
    );
    expect(screen.getByRole("link", { name: "Manage people" })).toHaveAttribute("href", "/users");
    expect(screen.getByRole("link", { name: "Manage teams" })).toHaveAttribute("href", "/teams");
    expect(screen.getByRole("link", { name: "Manage job roles" })).toHaveAttribute(
      "href",
      "/job-roles",
    );
    fireEvent.click(screen.getByRole("button", { name: "Import another JSON" }));
    expect(onImportAnother).toHaveBeenCalledOnce();
  });
});
