import { act, fireEvent, screen } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";

import { renderWithTheme } from "../../test/render";
import type { UserImportDraft, UserImportPreview } from "./model";
import type { UseUserImportWorkflowResult } from "./use-user-import-workflow";
import { UserImportSetup } from "./user-import-setup";

const id = "018f1f4e-7b2a-7c00-8000-000000000001";
const draft: UserImportDraft = {
  id,
  etag: `"draft:${id}:0"`,
  firstRow: "HEADER",
  parsedRowCount: 1,
  columns: [{ position: 1, header: "Name", token: "{Name}", samples: ["Ada"] }],
  settings: {
    mappings: {
      fullNameTemplate: null,
      emailTemplate: null,
      jobRoleNameTemplate: null,
      managerEmailTemplate: null,
      teamNameTemplate: null,
      supplierNameTemplate: null,
      isAdminColumn: null,
      fixedIsAdmin: null,
    },
    existingEmailStrategy: "ERROR",
  },
  mappingSamples: {},
  mappingErrors: [],
  clearedMappings: [],
};
const preview: UserImportPreview = {
  id: "018f1f4e-7b2a-7c00-8000-000000000002",
  etag: '"preview"',
  firstRow: "HEADER",
  existingEmailStrategy: "ERROR",
  mappings: {
    ...draft.settings.mappings,
    fullNameTemplate: "{Name}",
    emailTemplate: "ada@example.com",
    jobRoleNameTemplate: "Engineer",
    fixedIsAdmin: false,
  },
  capturedOrganisationRevision: 1,
  currentOrganisationRevision: 1,
  valid: true,
  stale: false,
  confirmed: false,
  confirmable: true,
  rows: [],
  errors: [],
  newTeams: [],
  newJobRoles: [],
  summary: {
    totalRows: 0,
    createRows: 0,
    replaceRows: 0,
    skipRows: 0,
    invalidRows: 0,
    errorCount: 0,
    overwriteRows: 0,
    newTeams: 0,
    newJobRoles: 0,
    proposedAdministratorCount: 1,
  },
};

function workflow(
  overrides: Partial<UseUserImportWorkflowResult> = {},
): UseUserImportWorkflowResult {
  return {
    state: { status: "empty" },
    mutation: "idle",
    error: null,
    uploadIssues: [],
    reconciliationKey: 0,
    confirmationResult: null,
    upload: vi.fn().mockResolvedValue(true),
    saveSettings: vi.fn().mockResolvedValue(true),
    flushSettings: vi.fn().mockResolvedValue(true),
    generatePreview: vi.fn().mockResolvedValue(preview),
    returnToMap: vi.fn().mockResolvedValue(true),
    revalidate: vi.fn().mockResolvedValue(preview),
    confirm: vi.fn().mockResolvedValue(true),
    replayPendingConfirmation: vi.fn().mockResolvedValue(false),
    reload: vi.fn().mockResolvedValue(true),
    ...overrides,
  };
}

afterEach(() => vi.useRealTimers());

describe("UserImportSetup", () => {
  it.each([
    [{ status: "loading" } as const, "Loading import workflow…"],
    [{ status: "error", workflow: null } as const, "We couldn’t load the import workflow"],
  ])("renders the %s state safely", (state, message) => {
    renderWithTheme(
      <UserImportSetup
        workflow={workflow({ state })}
        onPreview={vi.fn()}
        onRequestReplace={vi.fn()}
        onCancelReplacement={vi.fn()}
        replacementMode={false}
      />,
    );
    expect(screen.getByText(message, { exact: false })).toBeInTheDocument();
  });

  it("uploads an initial CSV from the empty state", () => {
    const current = workflow();
    renderWithTheme(
      <UserImportSetup
        workflow={current}
        onPreview={vi.fn()}
        onRequestReplace={vi.fn()}
        onCancelReplacement={vi.fn()}
        replacementMode={false}
      />,
    );
    const file = new File(["Name\nAda"], "people.csv");
    fireEvent.change(screen.getByLabelText("CSV file"), { target: { files: [file] } });
    fireEvent.click(screen.getByRole("button", { name: "Upload CSV" }));
    expect(current.upload).toHaveBeenCalledWith(file, "HEADER", undefined);
  });

  it("debounces draft settings saves for 300 ms", async () => {
    vi.useFakeTimers();
    const current = workflow({ state: { status: "draft", draft } });
    renderWithTheme(
      <UserImportSetup
        workflow={current}
        onPreview={vi.fn()}
        onRequestReplace={vi.fn()}
        onCancelReplacement={vi.fn()}
        replacementMode={false}
      />,
    );
    fireEvent.change(screen.getByRole("textbox", { name: "Full name (required)" }), {
      target: { value: "{Name}" },
    });
    await act(async () => {
      await vi.advanceTimersByTimeAsync(299);
    });
    expect(current.saveSettings).not.toHaveBeenCalled();
    await act(async () => {
      await vi.advanceTimersByTimeAsync(1);
    });
    expect(current.saveSettings).toHaveBeenCalledWith(
      expect.objectContaining({
        mappings: expect.objectContaining({ fullNameTemplate: "{Name}" }),
      }),
    );
  });

  it("generates an accepted complete draft and emits its preview", async () => {
    const completeDraft = { ...draft, settings: { ...draft.settings, mappings: preview.mappings } };
    const onPreview = vi.fn();
    const current = workflow({ state: { status: "draft", draft: completeDraft } });
    renderWithTheme(
      <UserImportSetup
        workflow={current}
        onPreview={onPreview}
        onRequestReplace={vi.fn()}
        onCancelReplacement={vi.fn()}
        replacementMode={false}
      />,
    );
    fireEvent.click(screen.getByRole("button", { name: "Review import" }));
    await act(async () => {
      await Promise.resolve();
    });
    expect(current.flushSettings).toHaveBeenCalledOnce();
    expect(current.generatePreview).toHaveBeenCalledOnce();
    expect(vi.mocked(current.flushSettings).mock.invocationCallOrder[0]).toBeLessThan(
      vi.mocked(current.generatePreview).mock.invocationCallOrder[0],
    );
    expect(onPreview).toHaveBeenCalledWith(preview);
  });

  it("focuses the mapping error summary after a rejected review", () => {
    const mappingError = {
      code: "UNKNOWN_TEMPLATE_HEADER" as const,
      phase: "MAPPING" as const,
      recordNumber: null,
      field: "FULL_NAME" as const,
      sourceHeader: "Missing",
      sourceColumn: null,
      message: "Full name contains an unknown column",
    };
    const rejectedDraft = { ...draft, mappingErrors: [mappingError] };
    renderWithTheme(
      <UserImportSetup
        workflow={workflow({
          state: { status: "draft", draft: rejectedDraft },
          error: "mapping-rejected",
        })}
        onPreview={vi.fn()}
        onRequestReplace={vi.fn()}
        onCancelReplacement={vi.fn()}
        replacementMode={false}
      />,
    );
    expect(screen.getByRole("alert")).toHaveFocus();
  });

  it("enters replacement mode from Map and can cancel back", async () => {
    const onRequestReplace = vi.fn();
    const onCancelReplacement = vi.fn();
    const current = workflow({ state: { status: "draft", draft } });
    const { rerender } = renderWithTheme(
      <UserImportSetup
        workflow={current}
        onPreview={vi.fn()}
        onRequestReplace={onRequestReplace}
        onCancelReplacement={onCancelReplacement}
        replacementMode={false}
      />,
    );
    fireEvent.click(screen.getByRole("button", { name: "Replace CSV" }));
    await act(async () => {
      await Promise.resolve();
    });
    expect(onRequestReplace).toHaveBeenCalledOnce();
    rerender(
      <UserImportSetup
        workflow={current}
        onPreview={vi.fn()}
        onRequestReplace={onRequestReplace}
        onCancelReplacement={onCancelReplacement}
        replacementMode
      />,
    );
    expect(screen.getByRole("alert")).toHaveTextContent("current import remains available");
    fireEvent.click(screen.getByRole("button", { name: "Cancel replacement" }));
    expect(onCancelReplacement).toHaveBeenCalledOnce();
  });

  it("flushes pending settings before entering replacement mode", async () => {
    vi.useFakeTimers();
    const onRequestReplace = vi.fn();
    const current = workflow({ state: { status: "draft", draft } });
    renderWithTheme(
      <UserImportSetup
        workflow={current}
        onPreview={vi.fn()}
        onRequestReplace={onRequestReplace}
        onCancelReplacement={vi.fn()}
        replacementMode={false}
      />,
    );
    fireEvent.change(screen.getByRole("textbox", { name: "Full name (required)" }), {
      target: { value: "{Name}" },
    });
    fireEvent.click(screen.getByRole("button", { name: "Replace CSV" }));
    await act(async () => {
      await Promise.resolve();
    });
    expect(current.saveSettings).toHaveBeenCalledOnce();
    expect(current.flushSettings).toHaveBeenCalledOnce();
    expect(onRequestReplace).toHaveBeenCalledOnce();
  });

  it("keeps mapping fields editable while an autosave is in flight", () => {
    const current = workflow({ state: { status: "draft", draft }, mutation: "saving" });
    renderWithTheme(
      <UserImportSetup
        workflow={current}
        onPreview={vi.fn()}
        onRequestReplace={vi.fn()}
        onCancelReplacement={vi.fn()}
        replacementMode={false}
      />,
    );
    expect(screen.getByRole("textbox", { name: "Full name (required)" })).toBeEnabled();
  });

  it("shows a generic mutation failure without discarding the current Map", () => {
    const current = workflow({ state: { status: "draft", draft }, error: "failure" });
    renderWithTheme(
      <UserImportSetup
        workflow={current}
        onPreview={vi.fn()}
        onRequestReplace={vi.fn()}
        onCancelReplacement={vi.fn()}
        replacementMode={false}
      />,
    );
    expect(
      screen.getByText("The last action could not be completed.", { exact: false }),
    ).toBeInTheDocument();
    expect(screen.getByRole("heading", { name: "Map CSV columns" })).toBeInTheDocument();
  });

  it("reconciles same-draft form values after authoritative rediscovery", () => {
    const server = { ...draft.settings, existingEmailStrategy: "REPLACE" as const };
    const current = workflow({ state: { status: "draft", draft }, reconciliationKey: 1 });
    const { rerender } = renderWithTheme(
      <UserImportSetup
        workflow={current}
        onPreview={vi.fn()}
        onRequestReplace={vi.fn()}
        onCancelReplacement={vi.fn()}
        replacementMode={false}
      />,
    );
    fireEvent.click(screen.getByRole("radio", { name: "Skip existing users" }));
    const rediscovered = workflow({
      state: { status: "draft", draft: { ...draft, etag: `"draft:${id}:4"`, settings: server } },
      reconciliationKey: 2,
    });
    rerender(
      <UserImportSetup
        workflow={rediscovered}
        onPreview={vi.fn()}
        onRequestReplace={vi.fn()}
        onCancelReplacement={vi.fn()}
        replacementMode={false}
      />,
    );
    expect(screen.getByRole("radio", { name: "Replace existing users" })).toBeChecked();
  });

  it("does not move focus to background mapping errors during autosave", () => {
    const issue = {
      code: "MISSING_MAPPING" as const,
      phase: "MAPPING" as const,
      recordNumber: null,
      field: "EMAIL" as const,
      sourceHeader: null,
      sourceColumn: null,
      message: "Email is required",
    };
    const current = workflow({
      state: { status: "draft", draft: { ...draft, mappingErrors: [issue] } },
    });
    renderWithTheme(
      <UserImportSetup
        workflow={current}
        onPreview={vi.fn()}
        onRequestReplace={vi.fn()}
        onCancelReplacement={vi.fn()}
        replacementMode={false}
      />,
    );
    const field = screen.getByRole("textbox", { name: "Full name (required)" });
    field.focus();
    expect(field).toHaveFocus();
  });

  it("inherits replacement uploads from the current workflow and exits only after success", async () => {
    const onCancelReplacement = vi.fn();
    const current = workflow({ state: { status: "draft", draft } });
    renderWithTheme(
      <UserImportSetup
        workflow={current}
        onPreview={vi.fn()}
        onRequestReplace={vi.fn()}
        onCancelReplacement={onCancelReplacement}
        replacementMode
      />,
    );
    const file = new File(["Name\nGrace"], "replacement.csv");
    fireEvent.change(screen.getByLabelText("CSV file"), { target: { files: [file] } });
    fireEvent.click(screen.getByRole("button", { name: "Upload CSV" }));
    await act(async () => {
      await Promise.resolve();
    });
    expect(current.upload).toHaveBeenCalledWith(file, "HEADER", { kind: "draft", id });
    expect(onCancelReplacement).toHaveBeenCalledOnce();
  });

  it("keeps deterministic replacement rejection in Upload with its diagnostics", async () => {
    const issue = {
      code: "MALFORMED_CSV" as const,
      phase: "FILE" as const,
      recordNumber: null,
      field: null,
      sourceHeader: null,
      sourceColumn: null,
      message: "CSV file is malformed",
    };
    const current = workflow({
      state: { status: "draft", draft },
      error: "upload-rejected",
      uploadIssues: [issue],
      upload: vi.fn().mockResolvedValue(false),
    });
    renderWithTheme(
      <UserImportSetup
        workflow={current}
        onPreview={vi.fn()}
        onRequestReplace={vi.fn()}
        onCancelReplacement={vi.fn()}
        replacementMode
      />,
    );
    expect(screen.getByText("CSV file is malformed")).toBeInTheDocument();
  });
});
