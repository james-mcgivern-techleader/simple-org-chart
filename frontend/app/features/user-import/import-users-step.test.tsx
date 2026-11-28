import { fireEvent, screen } from "@testing-library/react";
import { describe, expect, it } from "vitest";

import { renderWithTheme } from "../../test/render";
import { ImportUsersStep } from "./import-users-step";
import type { UserImportIssue, UserImportPreview, UserImportPreviewRow } from "./model";

function importRow(recordNumber: number, invalid = false): UserImportPreviewRow {
  return {
    recordNumber,
    action: invalid ? "INVALID" : "CREATE",
    existingUserId: null,
    values: {
      fullName: `User ${recordNumber}`,
      email: `user${recordNumber}@example.com`,
      managerEmail: null,
      teamName: null,
      jobRoleName: "Engineer",
      supplierName: null,
      isAdmin: false,
    },
    overwriteFields: [],
    errorCodes: invalid ? ["INVALID_EMAIL"] : [],
  };
}

function issue(recordNumber: number | null): UserImportIssue {
  return {
    code: recordNumber === null ? "ADMINISTRATOR_REQUIRED" : "INVALID_EMAIL",
    phase: recordNumber === null ? "PROPOSED_STATE" : "ROW",
    recordNumber,
    field: recordNumber === null ? null : "EMAIL",
    sourceHeader: null,
    sourceColumn: null,
    message:
      recordNumber === null
        ? "Import must leave at least one administrator"
        : "Import email value is invalid",
  };
}

function preview(overrides: Partial<UserImportPreview> = {}): UserImportPreview {
  const rows = Array.from({ length: 60 }, (_, index) => importRow(index + 2, index === 54));
  return {
    id: "018f1f4e-7b2a-7c00-8000-000000000001",
    etag: '"preview-etag"',
    firstRow: "HEADER",
    existingEmailStrategy: "ERROR",
    mappings: {
      fullNameTemplate: "{Name}",
      emailTemplate: "{Email}",
      jobRoleNameTemplate: "{Role}",
      managerEmailTemplate: null,
      teamNameTemplate: null,
      supplierNameTemplate: null,
      isAdminColumn: null,
      fixedIsAdmin: false,
    },
    capturedOrganisationRevision: 1,
    currentOrganisationRevision: 1,
    valid: false,
    stale: false,
    confirmed: false,
    confirmable: false,
    rows,
    errors: [issue(56)],
    newTeams: [],
    newJobRoles: [],
    summary: {
      totalRows: 60,
      createRows: 59,
      replaceRows: 0,
      skipRows: 0,
      invalidRows: 1,
      errorCount: 1,
      overwriteRows: 0,
      newTeams: 0,
      newJobRoles: 0,
      proposedAdministratorCount: 1,
    },
    ...overrides,
  };
}

describe("ImportUsersStep", () => {
  it("starts with all rows, preserves order, and filters before pagination", () => {
    renderWithTheme(<ImportUsersStep preview={preview()} />);

    expect(screen.getByRole("heading", { name: "Review users" })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "All rows" })).toHaveAttribute(
      "aria-pressed",
      "true",
    );
    expect(screen.getByText("60 of 60 rows in this view.")).toBeInTheDocument();
    expect(screen.getByText("User 2")).toBeInTheDocument();
    expect(screen.queryByText("User 52")).not.toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Go to next page" }));
    expect(screen.getByText("User 52")).toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: "Errors only" }));
    expect(screen.getByRole("button", { name: "Errors only" })).toHaveAttribute(
      "aria-pressed",
      "true",
    );
    expect(screen.getByText("1 of 60 rows in this view.")).toBeInTheDocument();
    expect(screen.getByText("User 56")).toBeInTheDocument();
    expect(screen.queryByText("User 52")).not.toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Go to next page" })).toBeDisabled();
  });

  it("resets pagination when an equally large Errors only result is selected", () => {
    const invalidRows = Array.from({ length: 60 }, (_, index) => importRow(index + 2, true));
    const current = preview({
      rows: invalidRows,
      summary: {
        ...preview().summary,
        createRows: 0,
        invalidRows: 60,
        errorCount: 60,
      },
    });
    renderWithTheme(<ImportUsersStep preview={current} />);

    fireEvent.click(screen.getByRole("button", { name: "Go to next page" }));
    expect(screen.getByText("User 52")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Errors only" }));
    expect(screen.getByText("User 2")).toBeInTheDocument();
    expect(screen.queryByText("User 52")).not.toBeInTheDocument();
  });

  it("keeps a global-only issue visible when Errors only has no rows", () => {
    const globalIssue = issue(null);
    const current = preview({
      rows: [importRow(2)],
      errors: [globalIssue],
      summary: {
        totalRows: 1,
        createRows: 1,
        replaceRows: 0,
        skipRows: 0,
        invalidRows: 0,
        errorCount: 1,
        overwriteRows: 0,
        newTeams: 0,
        newJobRoles: 0,
        proposedAdministratorCount: 0,
      },
    });
    renderWithTheme(<ImportUsersStep preview={current} />);

    fireEvent.click(screen.getByRole("button", { name: "Errors only" }));
    expect(screen.getByRole("alert")).toHaveTextContent(
      "Import must leave at least one administrator",
    );
    expect(screen.getByText("No rows have row-specific errors.")).toBeInTheDocument();
    expect(screen.getByText("0 of 1 rows in this view.")).toBeInTheDocument();
  });

  it("focuses the issue summary whenever the focus key advances", () => {
    const current = preview({ rows: [importRow(2)], errors: [issue(null)] });
    const { rerender } = renderWithTheme(<ImportUsersStep issueFocusKey={0} preview={current} />);
    expect(screen.getByRole("alert")).not.toHaveFocus();

    rerender(<ImportUsersStep issueFocusKey={1} preview={current} />);
    expect(screen.getByRole("alert")).toHaveFocus();
    screen.getByRole("button", { name: "All rows" }).focus();
    rerender(<ImportUsersStep issueFocusKey={2} preview={current} />);
    expect(screen.getByRole("alert")).toHaveFocus();
  });
});
