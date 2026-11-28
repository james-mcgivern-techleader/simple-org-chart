import { act, fireEvent, screen, waitFor } from "@testing-library/react";
import { useState } from "react";
import { describe, expect, it, vi } from "vitest";

import { renderWithTheme } from "../../test/render";
import type { UserImportIssue, UserImportPreview } from "./model";
import { UserImportReview, type UserImportReviewProps } from "./user-import-review";

const globalIssue: UserImportIssue = {
  code: "ADMINISTRATOR_REQUIRED",
  phase: "PROPOSED_STATE",
  recordNumber: null,
  field: null,
  sourceHeader: null,
  sourceColumn: null,
  message: "Import must leave at least one administrator",
};

const basePreview: UserImportPreview = {
  id: "018f1f4e-7b2a-7c00-8000-000000000001",
  etag: '"preview-etag"',
  firstRow: "HEADER",
  existingEmailStrategy: "ERROR",
  mappings: {
    fullNameTemplate: "{Name}",
    emailTemplate: "{Email}",
    jobRoleNameTemplate: "{Role}",
    managerEmailTemplate: null,
    teamNameTemplate: "{Team}",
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
        isAdmin: false,
      },
      overwriteFields: [],
      errorCodes: [],
    },
  ],
  errors: [],
  newTeams: [{ name: "Platform", colour: "#ffffff", referencedRowCount: 1 }],
  newJobRoles: [{ name: "Engineer", referencedRowCount: 1 }],
  summary: {
    totalRows: 1,
    createRows: 1,
    replaceRows: 0,
    skipRows: 0,
    invalidRows: 0,
    errorCount: 0,
    overwriteRows: 0,
    newTeams: 1,
    newJobRoles: 1,
    proposedAdministratorCount: 1,
  },
};

function preview(overrides: Partial<UserImportPreview> = {}): UserImportPreview {
  return { ...basePreview, ...overrides };
}

function props(overrides: Partial<UserImportReviewProps> = {}): UserImportReviewProps {
  return {
    preview: basePreview,
    initialStep: null,
    busy: false,
    onBackToMap: vi.fn().mockResolvedValue(true),
    onReplaceCsv: vi.fn(),
    onReachConfirm: vi.fn(),
    onStepChange: vi.fn(),
    ...overrides,
  };
}

function deferred<T>() {
  let resolve!: (value: T) => void;
  let reject!: (reason?: unknown) => void;
  const promise = new Promise<T>((next, fail) => {
    resolve = next;
    reject = fail;
  });
  return { promise, resolve, reject };
}

describe("UserImportReview", () => {
  it("starts at the first review and moves through review steps with heading focus", async () => {
    const onStepChange = vi.fn();
    renderWithTheme(<UserImportReview {...props({ onStepChange })} />);

    expect(screen.getByRole("heading", { name: "Review new teams" })).toBeInTheDocument();
    await waitFor(() => expect(onStepChange).toHaveBeenLastCalledWith("teams"));
    fireEvent.click(screen.getByRole("button", { name: "Next" }));
    await waitFor(() =>
      expect(screen.getByRole("heading", { name: "Review new job roles" })).toHaveFocus(),
    );
    expect(onStepChange).toHaveBeenLastCalledWith("jobRoles");
    fireEvent.click(screen.getByRole("button", { name: "Next" }));
    await waitFor(() =>
      expect(screen.getByRole("heading", { name: "Review users" })).toHaveFocus(),
    );
    expect(onStepChange).toHaveBeenLastCalledWith("users");
    fireEvent.click(screen.getByRole("button", { name: "Back" }));
    await waitFor(() =>
      expect(screen.getByRole("heading", { name: "Review new job roles" })).toHaveFocus(),
    );
  });

  it.each([
    ["teams", "Review new teams"],
    ["jobRoles", "Review new job roles"],
    ["users", "Review users"],
  ] as const)("restores the available %s step", (initialStep, heading) => {
    renderWithTheme(<UserImportReview {...props({ initialStep })} />);
    expect(screen.getByRole("heading", { name: heading })).toBeInTheDocument();
  });

  it("clamps an unavailable initial and current catalogue step", async () => {
    const onStepChange = vi.fn();
    const { rerender } = renderWithTheme(
      <UserImportReview
        {...props({ initialStep: "teams", onStepChange, preview: preview({ newTeams: [] }) })}
      />,
    );
    expect(screen.getByRole("heading", { name: "Review new job roles" })).toBeInTheDocument();

    rerender(
      <UserImportReview
        {...props({
          initialStep: "teams",
          onStepChange,
          preview: preview({
            id: "018f1f4e-7b2a-7c00-8000-000000000002",
            newTeams: [],
            newJobRoles: [],
          }),
        })}
      />,
    );
    await waitFor(() =>
      expect(screen.getByRole("heading", { name: "Review users" })).toBeInTheDocument(),
    );
    expect(onStepChange).toHaveBeenLastCalledWith("users");
  });

  it("reports accepted step changes rather than callback identity changes", async () => {
    const firstCallback = vi.fn();
    const secondCallback = vi.fn();
    function UnstableCallbackParent() {
      const [second, setSecond] = useState(false);
      return (
        <>
          <button onClick={() => setSecond(true)}>Rerender parent</button>
          <UserImportReview
            {...props({
              initialStep: "users",
              onStepChange: second ? secondCallback : firstCallback,
            })}
          />
        </>
      );
    }
    renderWithTheme(<UnstableCallbackParent />);
    await waitFor(() => expect(firstCallback).toHaveBeenCalledOnce());

    fireEvent.click(screen.getByRole("button", { name: "Rerender parent" }));
    expect(secondCallback).not.toHaveBeenCalled();
  });

  it.each([
    [basePreview, "current"],
    [preview({ stale: true, confirmable: false }), "stale"],
  ])("hands a permitted %s preview to Confirm", (current) => {
    const onReachConfirm = vi.fn();
    renderWithTheme(
      <UserImportReview
        {...props({ initialStep: "users", onReachConfirm, preview: current as UserImportPreview })}
      />,
    );
    fireEvent.click(screen.getByRole("button", { name: "Next" }));
    expect(onReachConfirm).toHaveBeenCalledOnce();
  });

  it("keeps an invalid preview on Users and refocuses its issue summary", async () => {
    const onReachConfirm = vi.fn();
    const invalid = preview({
      valid: false,
      confirmable: false,
      errors: [globalIssue],
      summary: { ...basePreview.summary, errorCount: 1, proposedAdministratorCount: 0 },
    });
    renderWithTheme(
      <UserImportReview {...props({ initialStep: "users", onReachConfirm, preview: invalid })} />,
    );

    fireEvent.click(screen.getByRole("button", { name: "Next" }));
    await waitFor(() => expect(screen.getByRole("alert")).toHaveFocus());
    expect(onReachConfirm).not.toHaveBeenCalled();
    expect(screen.getByRole("heading", { name: "Review users" })).toBeInTheDocument();
  });

  it("starts a replacement preview in All rows even when the prior preview was filtered", () => {
    const first = preview({
      newTeams: [],
      newJobRoles: [],
      valid: false,
      confirmable: false,
      rows: [{ ...basePreview.rows[0], action: "INVALID", errorCodes: ["INVALID_EMAIL"] }],
      errors: [
        {
          ...globalIssue,
          code: "INVALID_EMAIL",
          phase: "ROW",
          recordNumber: 2,
          field: "EMAIL",
          message: "Import email value is invalid",
        },
      ],
    });
    const replacement = preview({
      id: "018f1f4e-7b2a-7c00-8000-000000000009",
      newTeams: [],
      newJobRoles: [],
    });
    const stableProps = props({ initialStep: "users" });
    function PreviewParent() {
      const [current, setCurrent] = useState(first);
      return (
        <>
          <button onClick={() => setCurrent(replacement)}>Load new preview</button>
          <UserImportReview {...stableProps} preview={current} />
        </>
      );
    }
    renderWithTheme(<PreviewParent />);
    fireEvent.click(screen.getByRole("button", { name: "Errors only" }));
    expect(screen.getByRole("button", { name: "Errors only" })).toHaveAttribute(
      "aria-pressed",
      "true",
    );

    fireEvent.click(screen.getByRole("button", { name: "Load new preview" }));
    expect(screen.getByRole("button", { name: "All rows" })).toHaveAttribute(
      "aria-pressed",
      "true",
    );
  });

  it.each([
    ["teams", "Review new teams"],
    ["jobRoles", "Review new job roles"],
    ["users", "Review users"],
  ] as const)("offers both correction paths on %s", (initialStep, heading) => {
    renderWithTheme(<UserImportReview {...props({ initialStep })} />);
    expect(screen.getByRole("heading", { name: heading })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Back to Map" })).toBeEnabled();
    expect(screen.getByRole("button", { name: "Replace CSV" })).toBeEnabled();
  });

  it("locks every action immediately while Back to Map is pending", async () => {
    const pending = deferred<boolean>();
    const onBackToMap = vi.fn(() => pending.promise);
    renderWithTheme(<UserImportReview {...props({ initialStep: "jobRoles", onBackToMap })} />);

    const backToMap = screen.getByRole("button", { name: "Back to Map" });
    fireEvent.click(backToMap);
    fireEvent.click(backToMap);
    expect(onBackToMap).toHaveBeenCalledOnce();
    for (const name of ["Back", "Next", "Back to Map", "Replace CSV"]) {
      expect(screen.getByRole("button", { name })).toBeDisabled();
    }
    await act(async () => pending.resolve(false));
    await waitFor(() => expect(screen.getByRole("button", { name: "Back to Map" })).toBeEnabled());
    expect(screen.getByRole("heading", { name: "Review new job roles" })).toBeInTheDocument();
  });

  it("unlocks after a rejected Back to Map callback", async () => {
    const pending = deferred<boolean>();
    renderWithTheme(
      <UserImportReview {...props({ initialStep: "users", onBackToMap: () => pending.promise })} />,
    );
    fireEvent.click(screen.getByRole("button", { name: "Back to Map" }));
    await act(async () => pending.reject(new Error("transition failed")));
    await waitFor(() => expect(screen.getByRole("button", { name: "Back to Map" })).toBeEnabled());
    expect(screen.getByRole("heading", { name: "Review users" })).toBeInTheDocument();
  });

  it("disables review and correction actions while the workflow is busy", () => {
    renderWithTheme(<UserImportReview {...props({ busy: true, initialStep: "jobRoles" })} />);
    for (const name of ["Back", "Next", "Back to Map", "Replace CSV"]) {
      expect(screen.getByRole("button", { name })).toBeDisabled();
    }
  });

  it("starts replacement mode only once", () => {
    const onReplaceCsv = vi.fn();
    renderWithTheme(<UserImportReview {...props({ initialStep: "users", onReplaceCsv })} />);
    const replace = screen.getByRole("button", { name: "Replace CSV" });
    fireEvent.click(replace);
    fireEvent.click(replace);
    expect(onReplaceCsv).toHaveBeenCalledOnce();
    expect(replace).toBeDisabled();
  });
});
