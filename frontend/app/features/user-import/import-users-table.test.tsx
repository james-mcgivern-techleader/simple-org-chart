import { fireEvent, screen, within } from "@testing-library/react";
import { describe, expect, it } from "vitest";

import { renderWithTheme } from "../../test/render";
import { ImportUsersTable } from "./import-users-table";
import type { UserImportIssue, UserImportPreviewRow } from "./model";

function row(
  overrides: Partial<UserImportPreviewRow> & { recordNumber: number },
): UserImportPreviewRow {
  return {
    action: "CREATE",
    existingUserId: null,
    values: {
      fullName: `Person ${overrides.recordNumber}`,
      email: `person${overrides.recordNumber}@example.com`,
      managerEmail: null,
      teamName: null,
      jobRoleName: "Engineer",
      supplierName: null,
      isAdmin: false,
    },
    overwriteFields: [],
    errorCodes: [],
    ...overrides,
  };
}

const rowIssue: UserImportIssue = {
  code: "INVALID_EMAIL",
  phase: "ROW",
  recordNumber: 4,
  field: "EMAIL",
  sourceHeader: "Email",
  sourceColumn: 2,
  message: "Import email value is invalid",
};

describe("ImportUsersTable", () => {
  it("renders every resolved field and null as an em dash", () => {
    renderWithTheme(
      <ImportUsersTable
        issues={[]}
        rows={[
          row({
            recordNumber: 2,
            values: {
              fullName: "Ada Lovelace",
              email: "ada@example.com",
              managerEmail: null,
              teamName: "Platform",
              jobRoleName: "Engineer",
              supplierName: null,
              isAdmin: true,
            },
          }),
        ]}
      />,
    );

    expect(
      within(screen.getByRole("table", { name: "Imported users" }))
        .getAllByRole("columnheader")
        .map((header) => header.textContent),
    ).toEqual([
      "Record",
      "Full name",
      "Email",
      "Manager email",
      "Team",
      "Job role",
      "Supplier",
      "Administrator",
      "Status",
      "Details",
    ]);
    const rendered = screen.getByText("Ada Lovelace").closest("tr");
    expect(rendered).not.toBeNull();
    expect(within(rendered!).getByText("2")).toBeInTheDocument();
    expect(within(rendered!).getByText("ada@example.com")).toBeInTheDocument();
    expect(within(rendered!).getByText("Platform")).toBeInTheDocument();
    expect(within(rendered!).getByText("Engineer")).toBeInTheDocument();
    expect(within(rendered!).getByText("Yes")).toBeInTheDocument();
    expect(within(rendered!).getAllByText("—")).toHaveLength(3);
  });

  it("labels create, skip, error, overwrite, and no-change outcomes", () => {
    renderWithTheme(
      <ImportUsersTable
        issues={[rowIssue]}
        rows={[
          row({
            recordNumber: 2,
            values: { ...row({ recordNumber: 2 }).values, fullName: "Created person" },
          }),
          row({
            recordNumber: 3,
            action: "SKIP",
            values: { ...row({ recordNumber: 3 }).values, fullName: "Skipped person" },
          }),
          row({
            recordNumber: 4,
            action: "INVALID",
            errorCodes: ["INVALID_EMAIL"],
            values: { ...row({ recordNumber: 4 }).values, fullName: "Invalid person" },
          }),
          row({
            recordNumber: 5,
            action: "REPLACE",
            existingUserId: "018f1f4e-7b2a-7c00-8000-000000000005",
            overwriteFields: [
              "FULL_NAME",
              "EMAIL",
              "MANAGER",
              "TEAM",
              "JOB_ROLE",
              "SUPPLIER_NAME",
              "ADMINISTRATOR",
            ],
            values: { ...row({ recordNumber: 5 }).values, fullName: "Changed person" },
          }),
          row({
            recordNumber: 6,
            action: "REPLACE",
            existingUserId: "018f1f4e-7b2a-7c00-8000-000000000006",
            values: { ...row({ recordNumber: 6 }).values, fullName: "Unchanged person" },
          }),
        ]}
      />,
    );

    expect(
      within(screen.getByText("Created person").closest("tr")!).getByText("Create"),
    ).toBeInTheDocument();
    expect(
      within(screen.getByText("Skipped person").closest("tr")!).getByText("Skipped"),
    ).toBeInTheDocument();
    const invalid = screen.getByText("Invalid person").closest("tr")!;
    expect(within(invalid).getByText("Error")).toBeInTheDocument();
    expect(within(invalid).getByText("Import email value is invalid")).toBeInTheDocument();
    const changed = screen.getByText("Changed person").closest("tr")!;
    expect(within(changed).getByText("Replace — overwrite")).toBeInTheDocument();
    for (const label of [
      "Full name",
      "Email",
      "Manager",
      "Team",
      "Job role",
      "Supplier",
      "Administrator",
    ]) {
      expect(within(changed).getByText(label)).toBeInTheDocument();
    }
    expect(
      within(screen.getByText("Unchanged person").closest("tr")!).getByText("No changes"),
    ).toBeInTheDocument();
  });

  it("paginates every returned row without adding edit or selection controls", () => {
    const rows = Array.from({ length: 51 }, (_, index) => row({ recordNumber: index + 2 }));
    renderWithTheme(<ImportUsersTable issues={[]} rows={rows} />);

    expect(screen.getByText("Person 2")).toBeInTheDocument();
    expect(screen.queryByText("Person 52")).not.toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Go to next page" }));
    expect(screen.getByText("Person 52")).toBeInTheDocument();
    expect(screen.queryByRole("textbox")).not.toBeInTheDocument();
    expect(screen.queryByRole("checkbox")).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /edit|delete|select/i })).not.toBeInTheDocument();
  });
});
