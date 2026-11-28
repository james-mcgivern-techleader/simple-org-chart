import { screen, waitFor } from "@testing-library/react";
import { MemoryRouter } from "react-router";
import { describe, expect, it, vi } from "vitest";

import { renderWithTheme } from "../../test/render";
import { ImportSummaryStep } from "./import-summary-step";
import type { UserImportConfirmationResult, UserImportPreview } from "./model";

const result: UserImportConfirmationResult = {
  previewId: "018f1f4e-7b2a-7c00-8000-000000000002",
  createdUsers: 3,
  updatedUsers: 2,
  createdJobRoles: 1,
  createdTeams: 1,
  organisationRevision: 43,
};
const preview = {
  id: result.previewId,
  summary: { skipRows: 4, replaceRows: 5, overwriteRows: 2 },
} as UserImportPreview;

describe("ImportSummaryStep", () => {
  it("uses durable results and augments them with confirmed preview-only counts", async () => {
    renderWithTheme(
      <MemoryRouter>
        <ImportSummaryStep onImportAnother={vi.fn()} preview={preview} result={result} />
      </MemoryRouter>,
    );
    expect(screen.getByText("Users created").nextSibling).toHaveTextContent("3");
    expect(screen.getByText("Users updated").nextSibling).toHaveTextContent("2");
    expect(screen.getByText("Job roles created").nextSibling).toHaveTextContent("1");
    expect(screen.getByText("Teams created").nextSibling).toHaveTextContent("1");
    expect(screen.getByText("Organisation revision").nextSibling).toHaveTextContent("43");
    expect(screen.getByText("Users skipped").nextSibling).toHaveTextContent("4");
    expect(screen.getByText("No-change replacements").nextSibling).toHaveTextContent("3");
    expect(screen.getByText(/new teams begin with a white colour/i)).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Manage users" })).toHaveAttribute("href", "/users");
    expect(screen.getByRole("link", { name: "Manage teams" })).toHaveAttribute("href", "/teams");
    expect(screen.getByRole("button", { name: "Import another CSV" })).toBeEnabled();
    await waitFor(() =>
      expect(screen.getByRole("heading", { name: "Import complete" })).toHaveFocus(),
    );
  });

  it("shows receipt-only durable counts after preview loss", () => {
    renderWithTheme(
      <MemoryRouter>
        <ImportSummaryStep onImportAnother={vi.fn()} result={result} />
      </MemoryRouter>,
    );
    expect(screen.getByText("Users created").nextSibling).toHaveTextContent("3");
    expect(screen.queryByText("Users skipped")).not.toBeInTheDocument();
    expect(screen.queryByText("No-change replacements")).not.toBeInTheDocument();
    expect(screen.getByText(/receipt was recovered/i)).toBeInTheDocument();
  });
});
