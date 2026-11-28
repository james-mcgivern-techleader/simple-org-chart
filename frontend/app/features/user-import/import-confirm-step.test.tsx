import { fireEvent, screen, waitFor } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";

import { renderWithTheme } from "../../test/render";
import { ImportConfirmStep } from "./import-confirm-step";
import type { UserImportPreview } from "./model";

const preview: UserImportPreview = {
  id: "018f1f4e-7b2a-7c00-8000-000000000002",
  etag: '"preview"',
  firstRow: "HEADER",
  existingEmailStrategy: "REPLACE",
  mappings: {
    fullNameTemplate: "{Name}",
    emailTemplate: "{Email}",
    jobRoleNameTemplate: "Engineer",
    managerEmailTemplate: null,
    teamNameTemplate: null,
    supplierNameTemplate: null,
    isAdminColumn: null,
    fixedIsAdmin: false,
  },
  capturedOrganisationRevision: 1,
  currentOrganisationRevision: 1,
  valid: true,
  stale: false,
  confirmed: false,
  confirmable: true,
  rows: [
    {
      recordNumber: 2,
      action: "CREATE",
      existingUserId: null,
      values: {
        fullName: "Ada",
        email: "ada@example.com",
        managerEmail: null,
        teamName: "Platform",
        jobRoleName: "Engineer",
        supplierName: null,
        isAdmin: true,
      },
      overwriteFields: [],
      errorCodes: [],
    },
    {
      recordNumber: 3,
      action: "REPLACE",
      existingUserId: "018f1f4e-7b2a-7c00-8000-000000000099",
      values: {
        fullName: "Grace",
        email: "grace@example.com",
        managerEmail: null,
        teamName: null,
        jobRoleName: "Engineer",
        supplierName: null,
        isAdmin: true,
      },
      overwriteFields: ["FULL_NAME", "ADMINISTRATOR"],
      errorCodes: [],
    },
  ],
  errors: [],
  newTeams: [{ name: "Platform", colour: "#ffffff", referencedRowCount: 1 }],
  newJobRoles: [{ name: "Engineer", referencedRowCount: 2 }],
  summary: {
    totalRows: 9,
    createRows: 3,
    replaceRows: 4,
    skipRows: 1,
    invalidRows: 1,
    errorCount: 1,
    overwriteRows: 2,
    newTeams: 1,
    newJobRoles: 1,
    proposedAdministratorCount: 5,
  },
};

describe("ImportConfirmStep", () => {
  it("shows consolidated import counts and focuses its heading", async () => {
    renderWithTheme(
      <ImportConfirmStep busy={false} onBack={vi.fn()} onConfirm={vi.fn()} preview={preview} />,
    );
    expect(screen.getByText("Total source rows").nextSibling).toHaveTextContent("9");
    expect(screen.getByText("Users to create").nextSibling).toHaveTextContent("3");
    expect(screen.getByText("Replacement users").nextSibling).toHaveTextContent("4");
    expect(screen.getByText("No-change replacements").nextSibling).toHaveTextContent("2");
    expect(screen.getByText("Users with overwrites").nextSibling).toHaveTextContent("2");
    expect(screen.getByText("Skipped users").nextSibling).toHaveTextContent("1");
    expect(screen.getByText("Invalid rows").nextSibling).toHaveTextContent("1");
    expect(screen.getByText("New teams").nextSibling).toHaveTextContent("1");
    expect(screen.getByText("New job roles").nextSibling).toHaveTextContent("1");
    expect(screen.getByText("Administrators after import").nextSibling).toHaveTextContent("5");
    expect(screen.getByText(/2 users will have existing fields overwritten/i)).toBeInTheDocument();
    expect(screen.getByText(/2 users will receive administrator access/i)).toBeInTheDocument();
    expect(screen.queryByText("Full name")).not.toBeInTheDocument();
    await waitFor(() =>
      expect(screen.getByRole("heading", { name: "Confirm import" })).toHaveFocus(),
    );
  });

  it("uses the exact effective import count and prevents duplicate actions while busy", () => {
    const onConfirm = vi.fn();
    const onBack = vi.fn();
    const { rerender } = renderWithTheme(
      <ImportConfirmStep busy={false} onBack={onBack} onConfirm={onConfirm} preview={preview} />,
    );
    fireEvent.click(screen.getByRole("button", { name: "Import 5 users" }));
    expect(onConfirm).toHaveBeenCalledOnce();
    rerender(<ImportConfirmStep busy onBack={onBack} onConfirm={onConfirm} preview={preview} />);
    expect(screen.getByRole("button", { name: "Import 5 users" })).toBeDisabled();
    expect(screen.getByRole("button", { name: "Back" })).toBeDisabled();
  });

  it.each([
    ["stale", { stale: true, confirmable: false }],
    ["invalid", { valid: false, confirmable: false }],
    ["confirmed", { confirmed: true, confirmable: false }],
  ])("disables confirmation for a %s preview", (_label, flags) => {
    renderWithTheme(
      <ImportConfirmStep
        busy={false}
        onBack={vi.fn()}
        onConfirm={vi.fn()}
        preview={{ ...preview, ...flags }}
      />,
    );
    expect(screen.getByRole("button", { name: "Import 5 users" })).toBeDisabled();
  });
});
