import { assign, fromPromise, setup, type SnapshotFrom } from "xstate";

import type {
  confirmImportPreview,
  createImportDraft,
  generateImportPreview,
  ImportInheritance,
  loadImportWorkflow,
  revalidateImportPreview,
  returnPreviewToDraft,
  updateImportDraftSettings,
} from "./api";
import type {
  FirstRow,
  UserImportConfirmationResult,
  UserImportDraft,
  UserImportDraftSettings,
  UserImportIssue,
  UserImportPreview,
  UserImportWorkflow,
} from "./model";
import type { PendingImportConfirmation } from "./pending-confirmation";

export type UserImportWorkflowState =
  | { status: "loading" }
  | { status: "empty" }
  | { status: "draft"; draft: UserImportDraft }
  | { status: "preview"; preview: UserImportPreview }
  | { status: "error"; workflow: UserImportWorkflow | null };

export type UserImportMutationStatus =
  "idle" | "saving" | "generating" | "uploading" | "revalidating" | "confirming";

export type UserImportWorkflowError = "failure" | "mapping-rejected" | "upload-rejected" | null;

export type UserImportMachineServices = {
  load: () => ReturnType<typeof loadImportWorkflow>;
  upload: (
    file: File,
    firstRow: FirstRow,
    inheritFrom?: ImportInheritance,
  ) => ReturnType<typeof createImportDraft>;
  saveSettings: (
    draft: UserImportDraft,
    settings: UserImportDraftSettings,
  ) => ReturnType<typeof updateImportDraftSettings>;
  generatePreview: (draft: UserImportDraft) => ReturnType<typeof generateImportPreview>;
  returnToMap: (preview: UserImportPreview) => ReturnType<typeof returnPreviewToDraft>;
  revalidate: (preview: UserImportPreview) => ReturnType<typeof revalidateImportPreview>;
  confirm: (pending: PendingImportConfirmation) => ReturnType<typeof confirmImportPreview>;
  savePendingConfirmation: (pending: PendingImportConfirmation) => void;
  clearPendingConfirmation: () => void;
  createIdempotencyKey: () => string;
};

export type UserImportCommand<T> = {
  id: number;
  complete: (value: T) => void;
};

export type UserImportMachineEvent =
  | { type: "RELOAD"; command: UserImportCommand<boolean> }
  | {
      type: "UPLOAD";
      file: File;
      firstRow: FirstRow;
      inheritFrom?: ImportInheritance;
      command: UserImportCommand<boolean>;
    }
  | {
      type: "SAVE_SETTINGS";
      settings: UserImportDraftSettings;
      command: UserImportCommand<boolean>;
    }
  | { type: "FLUSH_SETTINGS"; command: UserImportCommand<boolean> }
  | {
      type: "GENERATE_PREVIEW";
      command: UserImportCommand<UserImportPreview | null>;
    }
  | { type: "RETURN_TO_MAP"; command: UserImportCommand<boolean> }
  | { type: "REVALIDATE"; command: UserImportCommand<UserImportPreview | null> }
  | { type: "CONFIRM"; command: UserImportCommand<boolean> }
  | { type: "REPLAY_PENDING_CONFIRMATION"; command: UserImportCommand<boolean> };

export type UserImportMachineInput = {
  pendingConfirmation: PendingImportConfirmation | null;
};

type UserImportMachineContext = {
  workflow: UserImportWorkflow | null;
  error: UserImportWorkflowError;
  uploadIssues: UserImportIssue[];
  reconciliationKey: number;
  confirmationResult: UserImportConfirmationResult | null;
  pendingConfirmation: PendingImportConfirmation | null;
  activeReload: UserImportCommand<boolean> | null;
  activeSettings: {
    draft: UserImportDraft;
    settings: UserImportDraftSettings;
    reconciliation: "changed" | "indeterminate" | null;
  } | null;
  queuedSettings: UserImportDraftSettings | null;
  settingsWaiters: UserImportCommand<boolean>[];
  activeUpload: {
    file: File;
    firstRow: FirstRow;
    inheritFrom?: ImportInheritance;
    command: UserImportCommand<boolean>;
    originIdentity: string;
    reconciliation: "changed" | "indeterminate" | null;
  } | null;
  queuedFollowUp:
    | {
        kind: "upload";
        file: File;
        firstRow: FirstRow;
        inheritFrom?: ImportInheritance;
        command: UserImportCommand<boolean>;
      }
    | {
        kind: "generation";
        command: UserImportCommand<UserImportPreview | null>;
      }
    | null;
  activeGeneration: {
    draft: UserImportDraft;
    command: UserImportCommand<UserImportPreview | null>;
    reconciliation: "changed" | "indeterminate" | null;
  } | null;
  activeReturn: {
    preview: UserImportPreview;
    command: UserImportCommand<boolean>;
    reconciliation: "changed" | "indeterminate" | null;
  } | null;
  activeRevalidation: {
    preview: UserImportPreview;
    command: UserImportCommand<UserImportPreview | null>;
    reconciliation: "changed" | "indeterminate" | null;
  } | null;
  activeConfirmation: UserImportCommand<boolean> | null;
};

type LoadResult = Awaited<ReturnType<UserImportMachineServices["load"]>>;
type SaveResult = Awaited<ReturnType<UserImportMachineServices["saveSettings"]>>;
type UploadResult = Awaited<ReturnType<UserImportMachineServices["upload"]>>;
type GenerateResult = Awaited<ReturnType<UserImportMachineServices["generatePreview"]>>;
type ReturnResult = Awaited<ReturnType<UserImportMachineServices["returnToMap"]>>;
type RevalidateResult = Awaited<ReturnType<UserImportMachineServices["revalidate"]>>;
type ConfirmationResult = Awaited<ReturnType<UserImportMachineServices["confirm"]>>;

type ConfirmationPreparationInput = {
  previewId: string;
  etag: string;
};

type SaveInput = {
  draft: UserImportDraft;
  settings: UserImportDraftSettings;
};

type UploadInput = {
  file: File;
  firstRow: FirstRow;
  inheritFrom?: ImportInheritance;
};

function loadResultFrom(event: unknown): LoadResult {
  return (event as { output: LoadResult }).output;
}

function saveResultFrom(event: unknown): SaveResult {
  return (event as { output: SaveResult }).output;
}

function uploadResultFrom(event: unknown): UploadResult {
  return (event as { output: UploadResult }).output;
}

function generateResultFrom(event: unknown): GenerateResult {
  return (event as { output: GenerateResult }).output;
}

function returnResultFrom(event: unknown): ReturnResult {
  return (event as { output: ReturnResult }).output;
}

function revalidateResultFrom(event: unknown): RevalidateResult {
  return (event as { output: RevalidateResult }).output;
}

function confirmationResultFrom(event: unknown): ConfirmationResult {
  return (event as { output: ConfirmationResult }).output;
}

function pendingConfirmationFrom(event: unknown): PendingImportConfirmation {
  return (event as { output: PendingImportConfirmation }).output;
}

function canConfirmPreview(context: UserImportMachineContext): boolean {
  const workflow = context.workflow;
  if (context.confirmationResult !== null || workflow?.kind !== "preview") return false;
  const candidate = workflow.preview;
  return candidate.valid && !candidate.stale && !candidate.confirmed && candidate.confirmable;
}

function saveInputFrom(context: UserImportMachineContext): SaveInput {
  if (context.activeSettings === null) throw new Error("Settings state requires an active save");
  return { draft: context.activeSettings.draft, settings: context.activeSettings.settings };
}

function uploadInputFrom(context: UserImportMachineContext): UploadInput {
  if (context.activeUpload === null) throw new Error("Upload state requires an active command");
  const { file, firstRow, inheritFrom } = context.activeUpload;
  return { file, firstRow, inheritFrom };
}

function workflowIdentity(workflow: UserImportWorkflow): string {
  if (workflow.kind === "draft") return `draft:${workflow.draft.id}`;
  if (workflow.kind === "preview") return `preview:${workflow.preview.id}`;
  return "empty";
}

function provesSettingsSave(
  context: UserImportMachineContext,
  workflow: UserImportWorkflow,
): boolean {
  const operation = context.activeSettings;
  return (
    operation?.reconciliation === "indeterminate" &&
    workflow.kind === "draft" &&
    workflow.draft.id === operation.draft.id &&
    workflow.draft.etag !== operation.draft.etag
  );
}

function rejectCommand(event: Exclude<UserImportMachineEvent, { type: "RELOAD" }>) {
  if (event.type === "GENERATE_PREVIEW" || event.type === "REVALIDATE") {
    event.command.complete(null);
    return;
  }
  event.command.complete(false);
}

const machineSetup = setup({
  types: {} as {
    context: UserImportMachineContext;
    events: UserImportMachineEvent;
    input: UserImportMachineInput;
  },
  actors: {
    loadWorkflow: fromPromise<LoadResult>(async () => ({ status: "failure" })),
    saveSettings: fromPromise<SaveResult, SaveInput>(async () => ({ status: "failure" })),
    uploadDraft: fromPromise<UploadResult, UploadInput>(async () => ({ status: "failure" })),
    generatePreview: fromPromise<GenerateResult, UserImportDraft>(async () => ({
      status: "failure",
    })),
    returnToMap: fromPromise<ReturnResult, UserImportPreview>(async () => ({ status: "failure" })),
    revalidatePreview: fromPromise<RevalidateResult, UserImportPreview>(async () => ({
      status: "failure",
    })),
    prepareConfirmation: fromPromise<PendingImportConfirmation, ConfirmationPreparationInput>(
      async () => {
        throw new Error("Confirmation preparation service is not provided");
      },
    ),
    confirmPreview: fromPromise<ConfirmationResult, PendingImportConfirmation>(async () => ({
      status: "failure",
      indeterminate: false,
    })),
  },
  guards: {
    loadSucceeded: ({ event }) => loadResultFrom(event).status === "success",
    canSaveSettings: ({ context }) =>
      context.pendingConfirmation === null && context.workflow?.kind === "draft",
    saveSucceededWithQueuedSettings: ({ context, event }) =>
      saveResultFrom(event).status === "success" && context.queuedSettings !== null,
    saveSucceeded: ({ event }) => saveResultFrom(event).status === "success",
    saveSucceededWithUploadFollowUp: ({ context, event }) =>
      saveResultFrom(event).status === "success" && context.queuedFollowUp?.kind === "upload",
    saveSucceededWithGenerationFollowUp: ({ context, event }) =>
      saveResultFrom(event).status === "success" && context.queuedFollowUp?.kind === "generation",
    saveNeedsReconciliation: ({ event }) => {
      const status = saveResultFrom(event).status;
      return status === "changed" || status === "indeterminate";
    },
    settingsReconciliationProvenWithQueued: ({ context, event }) => {
      const result = loadResultFrom(event);
      return (
        result.status === "success" &&
        context.queuedSettings !== null &&
        provesSettingsSave(context, result.workflow)
      );
    },
    settingsReconciliationProven: ({ context, event }) => {
      const result = loadResultFrom(event);
      return result.status === "success" && provesSettingsSave(context, result.workflow);
    },
    settingsReconciliationProvenWithUploadFollowUp: ({ context, event }) => {
      const result = loadResultFrom(event);
      return (
        result.status === "success" &&
        context.queuedFollowUp?.kind === "upload" &&
        provesSettingsSave(context, result.workflow)
      );
    },
    settingsReconciliationProvenWithGenerationFollowUp: ({ context, event }) => {
      const result = loadResultFrom(event);
      return (
        result.status === "success" &&
        context.queuedFollowUp?.kind === "generation" &&
        provesSettingsSave(context, result.workflow)
      );
    },
    hasNoQueuedFollowUp: ({ context }) => context.queuedFollowUp === null,
    canUpload: ({ context }) => context.pendingConfirmation === null && context.workflow !== null,
    uploadSucceeded: ({ event }) => uploadResultFrom(event).status === "success",
    uploadRejected: ({ event }) => uploadResultFrom(event).status === "upload-rejected",
    uploadNeedsReconciliation: ({ event }) => {
      const status = uploadResultFrom(event).status;
      return status === "changed" || status === "indeterminate";
    },
    uploadReconciliationProven: ({ context, event }) => {
      const result = loadResultFrom(event);
      return (
        context.activeUpload?.reconciliation === "indeterminate" &&
        result.status === "success" &&
        workflowIdentity(result.workflow) !== context.activeUpload.originIdentity
      );
    },
    canGeneratePreview: ({ context }) =>
      context.pendingConfirmation === null && context.workflow?.kind === "draft",
    generationSucceeded: ({ event }) => generateResultFrom(event).status === "success",
    generationMappingRejected: ({ event }) =>
      generateResultFrom(event).status === "mapping-rejected",
    generationNeedsReconciliation: ({ event }) => {
      const status = generateResultFrom(event).status;
      return status === "changed" || status === "indeterminate";
    },
    generationReconciliationProven: ({ context, event }) => {
      const result = loadResultFrom(event);
      return (
        context.activeGeneration?.reconciliation === "indeterminate" &&
        result.status === "success" &&
        result.workflow.kind === "preview"
      );
    },
    canRevisePreview: ({ context }) =>
      context.pendingConfirmation === null && context.workflow?.kind === "preview",
    returnSucceeded: ({ event }) => returnResultFrom(event).status === "success",
    returnNeedsReconciliation: ({ event }) => {
      const status = returnResultFrom(event).status;
      return status === "changed" || status === "indeterminate";
    },
    returnReconciliationProven: ({ context, event }) => {
      const result = loadResultFrom(event);
      return (
        context.activeReturn?.reconciliation === "indeterminate" &&
        result.status === "success" &&
        result.workflow.kind === "draft"
      );
    },
    revalidationSucceeded: ({ event }) => revalidateResultFrom(event).status === "success",
    revalidationNeedsReconciliation: ({ event }) => {
      const status = revalidateResultFrom(event).status;
      return status === "changed" || status === "indeterminate";
    },
    revalidationReconciliationProven: ({ context, event }) => {
      const result = loadResultFrom(event);
      return (
        context.activeRevalidation?.reconciliation === "indeterminate" &&
        result.status === "success" &&
        result.workflow.kind === "preview" &&
        result.workflow.preview.id !== context.activeRevalidation.preview.id
      );
    },
    canUsePendingConfirmation: ({ context }) =>
      context.confirmationResult === null && context.pendingConfirmation !== null,
    canCreateConfirmation: ({ context }) =>
      context.pendingConfirmation === null && canConfirmPreview(context),
    confirmationSucceeded: ({ event }) => confirmationResultFrom(event).status === "success",
    confirmationIndeterminate: ({ event }) => {
      const result = confirmationResultFrom(event);
      return result.status === "failure" && result.indeterminate;
    },
    confirmationNeedsRediscovery: ({ event }) => {
      const status = confirmationResultFrom(event).status;
      return status === "stale" || status === "not-confirmable";
    },
  },
  actions: {
    rejectCommand: ({ event }) => {
      if (event.type !== "RELOAD") rejectCommand(event);
    },
    supersedeCommands: ({ context }) => {
      context.activeReload?.complete(false);
      for (const command of context.settingsWaiters) command.complete(false);
      context.activeUpload?.command.complete(false);
      context.activeGeneration?.command.complete(null);
      context.activeReturn?.command.complete(false);
      context.activeRevalidation?.command.complete(null);
      context.activeConfirmation?.complete(false);
      if (context.queuedFollowUp?.kind === "upload") {
        context.queuedFollowUp.command.complete(false);
      } else {
        context.queuedFollowUp?.command.complete(null);
      }
    },
    captureReload: assign({
      activeReload: ({ event }) => (event.type === "RELOAD" ? event.command : null),
      activeSettings: null,
      queuedSettings: null,
      settingsWaiters: () => [],
      activeUpload: null,
      queuedFollowUp: null,
      activeGeneration: null,
      activeReturn: null,
      activeRevalidation: null,
      activeConfirmation: null,
      error: null,
    }),
    completeReloadSuccessfully: ({ context }) => context.activeReload?.complete(true),
    completeReloadUnsuccessfully: ({ context }) => context.activeReload?.complete(false),
    adoptLoadedWorkflow: assign({
      workflow: ({ event }) => {
        const result = loadResultFrom(event);
        return result.status === "success" ? result.workflow : null;
      },
      error: null,
      reconciliationKey: ({ context }) => context.reconciliationKey + 1,
      activeReload: null,
    }),
    recordLoadFailure: assign({
      error: "failure",
      activeReload: null,
    }),
    completeFlushSuccessfully: ({ event }) => {
      if (event.type === "FLUSH_SETTINGS") event.command.complete(true);
    },
    captureSettingsSave: assign({
      activeSettings: ({ context, event }) =>
        event.type === "SAVE_SETTINGS" && context.workflow?.kind === "draft"
          ? {
              draft: context.workflow.draft,
              settings: event.settings,
              reconciliation: null,
            }
          : null,
      queuedSettings: null,
      settingsWaiters: ({ event }) => (event.type === "SAVE_SETTINGS" ? [event.command] : []),
      error: null,
    }),
    queueLatestSettings: assign({
      queuedSettings: ({ event }) => (event.type === "SAVE_SETTINGS" ? event.settings : null),
      settingsWaiters: ({ context, event }) =>
        event.type === "SAVE_SETTINGS"
          ? [...context.settingsWaiters, event.command]
          : context.settingsWaiters,
    }),
    joinSettingsFlush: assign({
      settingsWaiters: ({ context, event }) =>
        event.type === "FLUSH_SETTINGS"
          ? [...context.settingsWaiters, event.command]
          : context.settingsWaiters,
    }),
    completeSettingsBatchSuccessfully: ({ context }) => {
      for (const command of context.settingsWaiters) command.complete(true);
    },
    completeSettingsBatchUnsuccessfully: ({ context }) => {
      for (const command of context.settingsWaiters) command.complete(false);
    },
    completeQueuedFollowUpUnsuccessfully: ({ context }) => {
      if (context.queuedFollowUp?.kind === "upload") {
        context.queuedFollowUp.command.complete(false);
      } else {
        context.queuedFollowUp?.command.complete(null);
      }
    },
    adoptSavedDraftAndPromoteQueued: assign({
      workflow: ({ event }) => {
        const result = saveResultFrom(event);
        return result.status === "success" ? { kind: "draft", draft: result.draft } : null;
      },
      activeSettings: ({ context, event }) => {
        const result = saveResultFrom(event);
        return result.status === "success" && context.queuedSettings !== null
          ? { draft: result.draft, settings: context.queuedSettings, reconciliation: null }
          : null;
      },
      queuedSettings: null,
      error: null,
    }),
    adoptSavedDraftAndClearBatch: assign({
      workflow: ({ event }) => {
        const result = saveResultFrom(event);
        return result.status === "success" ? { kind: "draft", draft: result.draft } : null;
      },
      activeSettings: null,
      queuedSettings: null,
      settingsWaiters: () => [],
      error: null,
    }),
    recordSettingsFailure: assign({
      activeSettings: null,
      queuedSettings: null,
      settingsWaiters: () => [],
      queuedFollowUp: null,
      error: "failure",
    }),
    recordSettingsReconciliation: assign({
      activeSettings: ({ context, event }) => {
        const status = saveResultFrom(event).status;
        return context.activeSettings !== null &&
          (status === "changed" || status === "indeterminate")
          ? { ...context.activeSettings, reconciliation: status }
          : null;
      },
    }),
    adoptReconciledDraftAndPromoteQueued: assign({
      workflow: ({ event }) => {
        const result = loadResultFrom(event);
        return result.status === "success" ? result.workflow : null;
      },
      activeSettings: ({ context, event }) => {
        const result = loadResultFrom(event);
        return result.status === "success" &&
          result.workflow.kind === "draft" &&
          context.queuedSettings !== null
          ? {
              draft: result.workflow.draft,
              settings: context.queuedSettings,
              reconciliation: null,
            }
          : null;
      },
      queuedSettings: null,
      reconciliationKey: ({ context }) => context.reconciliationKey + 1,
      error: null,
    }),
    adoptReconciledWorkflowAndClearBatch: assign({
      workflow: ({ event }) => {
        const result = loadResultFrom(event);
        return result.status === "success" ? result.workflow : null;
      },
      activeSettings: null,
      queuedSettings: null,
      settingsWaiters: () => [],
      reconciliationKey: ({ context }) => context.reconciliationKey + 1,
      error: null,
    }),
    adoptUnprovenSettingsWorkflow: assign({
      workflow: ({ event }) => {
        const result = loadResultFrom(event);
        return result.status === "success" ? result.workflow : null;
      },
      activeSettings: null,
      queuedSettings: null,
      settingsWaiters: () => [],
      queuedFollowUp: null,
      reconciliationKey: ({ context }) => context.reconciliationKey + 1,
      error: "failure",
    }),
    recordSettingsReconciliationLoadFailure: assign({
      activeSettings: null,
      queuedSettings: null,
      settingsWaiters: () => [],
      queuedFollowUp: null,
      error: "failure",
    }),
    queueUploadFollowUp: assign({
      queuedFollowUp: ({ event }) =>
        event.type === "UPLOAD"
          ? {
              kind: "upload",
              file: event.file,
              firstRow: event.firstRow,
              inheritFrom: event.inheritFrom,
              command: event.command,
            }
          : null,
    }),
    queueGenerationFollowUp: assign({
      queuedFollowUp: ({ event }) =>
        event.type === "GENERATE_PREVIEW" ? { kind: "generation", command: event.command } : null,
    }),
    startQueuedUploadAfterSave: assign({
      workflow: ({ event }) => {
        const result = saveResultFrom(event);
        return result.status === "success" ? { kind: "draft", draft: result.draft } : null;
      },
      activeUpload: ({ context, event }) => {
        const result = saveResultFrom(event);
        const followUp = context.queuedFollowUp;
        return result.status === "success" && followUp?.kind === "upload"
          ? {
              file: followUp.file,
              firstRow: followUp.firstRow,
              inheritFrom: followUp.inheritFrom,
              command: followUp.command,
              originIdentity: workflowIdentity({ kind: "draft", draft: result.draft }),
              reconciliation: null,
            }
          : null;
      },
      activeSettings: null,
      queuedSettings: null,
      settingsWaiters: () => [],
      queuedFollowUp: null,
      uploadIssues: () => [],
      error: null,
    }),
    startQueuedUploadAfterReconciliation: assign({
      workflow: ({ event }) => {
        const result = loadResultFrom(event);
        return result.status === "success" ? result.workflow : null;
      },
      activeUpload: ({ context, event }) => {
        const result = loadResultFrom(event);
        const followUp = context.queuedFollowUp;
        return result.status === "success" && followUp?.kind === "upload"
          ? {
              file: followUp.file,
              firstRow: followUp.firstRow,
              inheritFrom: followUp.inheritFrom,
              command: followUp.command,
              originIdentity: workflowIdentity(result.workflow),
              reconciliation: null,
            }
          : null;
      },
      activeSettings: null,
      queuedSettings: null,
      settingsWaiters: () => [],
      queuedFollowUp: null,
      uploadIssues: () => [],
      reconciliationKey: ({ context }) => context.reconciliationKey + 1,
      error: null,
    }),
    startQueuedGenerationAfterSave: assign({
      workflow: ({ event }) => {
        const result = saveResultFrom(event);
        return result.status === "success" ? { kind: "draft", draft: result.draft } : null;
      },
      activeGeneration: ({ context, event }) => {
        const result = saveResultFrom(event);
        const followUp = context.queuedFollowUp;
        return result.status === "success" && followUp?.kind === "generation"
          ? { draft: result.draft, command: followUp.command, reconciliation: null }
          : null;
      },
      activeSettings: null,
      queuedSettings: null,
      settingsWaiters: () => [],
      queuedFollowUp: null,
      error: null,
    }),
    startQueuedGenerationAfterReconciliation: assign({
      workflow: ({ event }) => {
        const result = loadResultFrom(event);
        return result.status === "success" ? result.workflow : null;
      },
      activeGeneration: ({ context, event }) => {
        const result = loadResultFrom(event);
        const followUp = context.queuedFollowUp;
        return result.status === "success" &&
          result.workflow.kind === "draft" &&
          followUp?.kind === "generation"
          ? { draft: result.workflow.draft, command: followUp.command, reconciliation: null }
          : null;
      },
      activeSettings: null,
      queuedSettings: null,
      settingsWaiters: () => [],
      queuedFollowUp: null,
      reconciliationKey: ({ context }) => context.reconciliationKey + 1,
      error: null,
    }),
    captureUpload: assign({
      activeUpload: ({ context, event }) =>
        event.type === "UPLOAD" && context.workflow !== null
          ? {
              file: event.file,
              firstRow: event.firstRow,
              inheritFrom: event.inheritFrom,
              command: event.command,
              originIdentity: workflowIdentity(context.workflow),
              reconciliation: null,
            }
          : null,
      uploadIssues: () => [],
      error: null,
    }),
    completeUploadSuccessfully: ({ context }) => context.activeUpload?.command.complete(true),
    completeUploadUnsuccessfully: ({ context }) => context.activeUpload?.command.complete(false),
    adoptUploadedDraft: assign({
      workflow: ({ event }) => {
        const result = uploadResultFrom(event);
        return result.status === "success" ? { kind: "draft", draft: result.draft } : null;
      },
      activeUpload: null,
      uploadIssues: () => [],
      confirmationResult: null,
      error: null,
    }),
    recordUploadRejection: assign({
      activeUpload: null,
      uploadIssues: ({ event }) => {
        const result = uploadResultFrom(event);
        return result.status === "upload-rejected" ? result.issues : [];
      },
      error: "upload-rejected",
    }),
    recordUploadFailure: assign({
      activeUpload: null,
      error: "failure",
    }),
    recordUploadReconciliation: assign({
      activeUpload: ({ context, event }) => {
        const status = uploadResultFrom(event).status;
        return context.activeUpload !== null && (status === "changed" || status === "indeterminate")
          ? { ...context.activeUpload, reconciliation: status }
          : null;
      },
    }),
    adoptRecoveredUpload: assign({
      workflow: ({ event }) => {
        const result = loadResultFrom(event);
        return result.status === "success" ? result.workflow : null;
      },
      activeUpload: null,
      uploadIssues: () => [],
      confirmationResult: null,
      reconciliationKey: ({ context }) => context.reconciliationKey + 1,
      error: null,
    }),
    adoptUnprovenUploadWorkflow: assign({
      workflow: ({ event }) => {
        const result = loadResultFrom(event);
        return result.status === "success" ? result.workflow : null;
      },
      activeUpload: null,
      reconciliationKey: ({ context }) => context.reconciliationKey + 1,
      error: "failure",
    }),
    recordUploadReconciliationLoadFailure: assign({
      activeUpload: null,
      error: "failure",
    }),
    captureGeneration: assign({
      activeGeneration: ({ context, event }) =>
        event.type === "GENERATE_PREVIEW" && context.workflow?.kind === "draft"
          ? { draft: context.workflow.draft, command: event.command, reconciliation: null }
          : null,
      error: null,
    }),
    completeGenerationSuccessfully: ({ context, event }) => {
      const result = generateResultFrom(event);
      if (result.status === "success") context.activeGeneration?.command.complete(result.preview);
    },
    completeGenerationUnsuccessfully: ({ context }) =>
      context.activeGeneration?.command.complete(null),
    adoptGeneratedPreview: assign({
      workflow: ({ event }) => {
        const result = generateResultFrom(event);
        return result.status === "success" ? { kind: "preview", preview: result.preview } : null;
      },
      activeGeneration: null,
      error: null,
    }),
    adoptMappingRejectedDraft: assign({
      workflow: ({ event }) => {
        const result = generateResultFrom(event);
        return result.status === "mapping-rejected" ? { kind: "draft", draft: result.draft } : null;
      },
      activeGeneration: null,
      error: "mapping-rejected",
    }),
    recordGenerationFailure: assign({
      activeGeneration: null,
      error: "failure",
    }),
    recordGenerationReconciliation: assign({
      activeGeneration: ({ context, event }) => {
        const status = generateResultFrom(event).status;
        return context.activeGeneration !== null &&
          (status === "changed" || status === "indeterminate")
          ? { ...context.activeGeneration, reconciliation: status }
          : null;
      },
    }),
    completeRecoveredGeneration: ({ context, event }) => {
      const result = loadResultFrom(event);
      if (result.status === "success" && result.workflow.kind === "preview") {
        context.activeGeneration?.command.complete(result.workflow.preview);
      }
    },
    adoptGenerationRediscovery: assign({
      workflow: ({ event }) => {
        const result = loadResultFrom(event);
        return result.status === "success" ? result.workflow : null;
      },
      activeGeneration: null,
      reconciliationKey: ({ context }) => context.reconciliationKey + 1,
      error: null,
    }),
    adoptUnprovenGenerationWorkflow: assign({
      workflow: ({ event }) => {
        const result = loadResultFrom(event);
        return result.status === "success" ? result.workflow : null;
      },
      activeGeneration: null,
      reconciliationKey: ({ context }) => context.reconciliationKey + 1,
      error: "failure",
    }),
    recordGenerationReconciliationLoadFailure: assign({
      activeGeneration: null,
      error: "failure",
    }),
    captureReturn: assign({
      activeReturn: ({ context, event }) =>
        event.type === "RETURN_TO_MAP" && context.workflow?.kind === "preview"
          ? { preview: context.workflow.preview, command: event.command, reconciliation: null }
          : null,
      error: null,
    }),
    completeReturnSuccessfully: ({ context }) => context.activeReturn?.command.complete(true),
    completeReturnUnsuccessfully: ({ context }) => context.activeReturn?.command.complete(false),
    adoptReturnedDraft: assign({
      workflow: ({ event }) => {
        const result = returnResultFrom(event);
        return result.status === "success" ? { kind: "draft", draft: result.draft } : null;
      },
      activeReturn: null,
      error: null,
    }),
    recordReturnFailure: assign({
      activeReturn: null,
      error: "failure",
    }),
    recordReturnReconciliation: assign({
      activeReturn: ({ context, event }) => {
        const status = returnResultFrom(event).status;
        return context.activeReturn !== null && (status === "changed" || status === "indeterminate")
          ? { ...context.activeReturn, reconciliation: status }
          : null;
      },
    }),
    adoptReturnRediscovery: assign({
      workflow: ({ event }) => {
        const result = loadResultFrom(event);
        return result.status === "success" ? result.workflow : null;
      },
      activeReturn: null,
      reconciliationKey: ({ context }) => context.reconciliationKey + 1,
      error: null,
    }),
    adoptUnprovenReturnWorkflow: assign({
      workflow: ({ event }) => {
        const result = loadResultFrom(event);
        return result.status === "success" ? result.workflow : null;
      },
      activeReturn: null,
      reconciliationKey: ({ context }) => context.reconciliationKey + 1,
      error: "failure",
    }),
    recordReturnReconciliationLoadFailure: assign({
      activeReturn: null,
      error: "failure",
    }),
    captureRevalidation: assign({
      activeRevalidation: ({ context, event }) =>
        event.type === "REVALIDATE" && context.workflow?.kind === "preview"
          ? { preview: context.workflow.preview, command: event.command, reconciliation: null }
          : null,
      error: null,
    }),
    completeRevalidationSuccessfully: ({ context, event }) => {
      const result = revalidateResultFrom(event);
      if (result.status === "success") context.activeRevalidation?.command.complete(result.preview);
    },
    completeRevalidationUnsuccessfully: ({ context }) =>
      context.activeRevalidation?.command.complete(null),
    adoptRevalidatedPreview: assign({
      workflow: ({ event }) => {
        const result = revalidateResultFrom(event);
        return result.status === "success" ? { kind: "preview", preview: result.preview } : null;
      },
      activeRevalidation: null,
      error: null,
    }),
    recordRevalidationFailure: assign({
      activeRevalidation: null,
      error: "failure",
    }),
    recordRevalidationReconciliation: assign({
      activeRevalidation: ({ context, event }) => {
        const status = revalidateResultFrom(event).status;
        return context.activeRevalidation !== null &&
          (status === "changed" || status === "indeterminate")
          ? { ...context.activeRevalidation, reconciliation: status }
          : null;
      },
    }),
    completeRecoveredRevalidation: ({ context, event }) => {
      const result = loadResultFrom(event);
      if (result.status === "success" && result.workflow.kind === "preview") {
        context.activeRevalidation?.command.complete(result.workflow.preview);
      }
    },
    adoptRevalidationRediscovery: assign({
      workflow: ({ event }) => {
        const result = loadResultFrom(event);
        return result.status === "success" ? result.workflow : null;
      },
      activeRevalidation: null,
      reconciliationKey: ({ context }) => context.reconciliationKey + 1,
      error: null,
    }),
    adoptUnprovenRevalidationWorkflow: assign({
      workflow: ({ event }) => {
        const result = loadResultFrom(event);
        return result.status === "success" ? result.workflow : null;
      },
      activeRevalidation: null,
      reconciliationKey: ({ context }) => context.reconciliationKey + 1,
      error: "failure",
    }),
    recordRevalidationReconciliationLoadFailure: assign({
      activeRevalidation: null,
      error: "failure",
    }),
    captureConfirmation: assign({
      activeConfirmation: ({ event }) =>
        event.type === "CONFIRM" || event.type === "REPLAY_PENDING_CONFIRMATION"
          ? event.command
          : null,
      error: null,
    }),
    completeConfirmationSuccessfully: ({ context }) => context.activeConfirmation?.complete(true),
    completeConfirmationUnsuccessfully: ({ context }) =>
      context.activeConfirmation?.complete(false),
    adoptPreparedConfirmation: assign({
      pendingConfirmation: ({ event }) => pendingConfirmationFrom(event),
    }),
    recordConfirmationPreparationFailure: assign({
      activeConfirmation: null,
      error: "failure",
    }),
    adoptConfirmationSuccess: assign({
      confirmationResult: ({ event }) => {
        const result = confirmationResultFrom(event);
        return result.status === "success" ? result.result : null;
      },
      pendingConfirmation: null,
      activeConfirmation: null,
      error: null,
    }),
    recordIndeterminateConfirmation: assign({
      activeConfirmation: null,
      error: "failure",
    }),
    recordDefinitiveConfirmationFailure: assign({
      pendingConfirmation: null,
      activeConfirmation: null,
      error: "failure",
    }),
    prepareConfirmationRediscovery: assign({
      pendingConfirmation: null,
      activeConfirmation: null,
      error: null,
    }),
    adoptConfirmationRediscovery: assign({
      workflow: ({ event }) => {
        const result = loadResultFrom(event);
        return result.status === "success" ? result.workflow : null;
      },
      reconciliationKey: ({ context }) => context.reconciliationKey + 1,
      error: null,
    }),
    recordConfirmationRediscoveryFailure: assign({
      error: "failure",
    }),
    clearPendingConfirmationStorage: () => undefined,
  },
});

export const userImportMachine = machineSetup.createMachine({
  id: "userImport",
  initial: "loading",
  context: ({ input }) => ({
    workflow: null,
    error: null,
    uploadIssues: [],
    reconciliationKey: 0,
    confirmationResult: null,
    pendingConfirmation: input.pendingConfirmation,
    activeReload: null,
    activeSettings: null,
    queuedSettings: null,
    settingsWaiters: [],
    activeUpload: null,
    queuedFollowUp: null,
    activeGeneration: null,
    activeReturn: null,
    activeRevalidation: null,
    activeConfirmation: null,
  }),
  states: {
    loading: {
      invoke: {
        id: "loadWorkflow",
        src: "loadWorkflow",
        onDone: [
          {
            guard: "loadSucceeded",
            target: "idle",
            actions: ["completeReloadSuccessfully", "adoptLoadedWorkflow"],
          },
          {
            target: "error",
            actions: ["completeReloadUnsuccessfully", "recordLoadFailure"],
          },
        ],
        onError: {
          target: "error",
          actions: ["completeReloadUnsuccessfully", "recordLoadFailure"],
        },
      },
    },
    idle: {
      on: {
        SAVE_SETTINGS: {
          guard: "canSaveSettings",
          target: "savingSettings",
          actions: "captureSettingsSave",
        },
        FLUSH_SETTINGS: { actions: "completeFlushSuccessfully" },
        UPLOAD: {
          guard: "canUpload",
          target: "uploading",
          actions: "captureUpload",
        },
        GENERATE_PREVIEW: {
          guard: "canGeneratePreview",
          target: "generatingPreview",
          actions: "captureGeneration",
        },
        RETURN_TO_MAP: {
          guard: "canRevisePreview",
          target: "returningToMap",
          actions: "captureReturn",
        },
        REVALIDATE: {
          guard: "canRevisePreview",
          target: "revalidatingPreview",
          actions: "captureRevalidation",
        },
        CONFIRM: [
          {
            guard: "canUsePendingConfirmation",
            target: "confirming",
            actions: "captureConfirmation",
          },
          {
            guard: "canCreateConfirmation",
            target: "preparingConfirmation",
            actions: "captureConfirmation",
          },
        ],
        REPLAY_PENDING_CONFIRMATION: {
          guard: "canUsePendingConfirmation",
          target: "confirming",
          actions: "captureConfirmation",
        },
      },
    },
    savingSettings: {
      invoke: {
        id: "saveSettings",
        src: "saveSettings",
        input: ({ context }) => saveInputFrom(context),
        onDone: [
          {
            guard: "saveSucceededWithQueuedSettings",
            target: "savingSettings",
            reenter: true,
            actions: "adoptSavedDraftAndPromoteQueued",
          },
          {
            guard: "saveSucceededWithUploadFollowUp",
            target: "uploading",
            actions: ["completeSettingsBatchSuccessfully", "startQueuedUploadAfterSave"],
          },
          {
            guard: "saveSucceededWithGenerationFollowUp",
            target: "generatingPreview",
            actions: ["completeSettingsBatchSuccessfully", "startQueuedGenerationAfterSave"],
          },
          {
            guard: "saveSucceeded",
            target: "idle",
            actions: ["completeSettingsBatchSuccessfully", "adoptSavedDraftAndClearBatch"],
          },
          {
            guard: "saveNeedsReconciliation",
            target: "reconcilingSettings",
            actions: "recordSettingsReconciliation",
          },
          {
            target: "idle",
            actions: [
              "completeSettingsBatchUnsuccessfully",
              "completeQueuedFollowUpUnsuccessfully",
              "recordSettingsFailure",
            ],
          },
        ],
        onError: {
          target: "idle",
          actions: [
            "completeSettingsBatchUnsuccessfully",
            "completeQueuedFollowUpUnsuccessfully",
            "recordSettingsFailure",
          ],
        },
      },
      on: {
        SAVE_SETTINGS: { actions: "queueLatestSettings" },
        FLUSH_SETTINGS: { actions: "joinSettingsFlush" },
        UPLOAD: {
          guard: "hasNoQueuedFollowUp",
          actions: "queueUploadFollowUp",
        },
        GENERATE_PREVIEW: {
          guard: "hasNoQueuedFollowUp",
          actions: "queueGenerationFollowUp",
        },
      },
    },
    reconcilingSettings: {
      invoke: {
        id: "reconcileSettings",
        src: "loadWorkflow",
        onDone: [
          {
            guard: "settingsReconciliationProvenWithQueued",
            target: "savingSettings",
            actions: "adoptReconciledDraftAndPromoteQueued",
          },
          {
            guard: "settingsReconciliationProvenWithUploadFollowUp",
            target: "uploading",
            actions: ["completeSettingsBatchSuccessfully", "startQueuedUploadAfterReconciliation"],
          },
          {
            guard: "settingsReconciliationProvenWithGenerationFollowUp",
            target: "generatingPreview",
            actions: [
              "completeSettingsBatchSuccessfully",
              "startQueuedGenerationAfterReconciliation",
            ],
          },
          {
            guard: "settingsReconciliationProven",
            target: "idle",
            actions: ["completeSettingsBatchSuccessfully", "adoptReconciledWorkflowAndClearBatch"],
          },
          {
            guard: "loadSucceeded",
            target: "idle",
            actions: [
              "completeSettingsBatchUnsuccessfully",
              "completeQueuedFollowUpUnsuccessfully",
              "adoptUnprovenSettingsWorkflow",
            ],
          },
          {
            target: "error",
            actions: [
              "completeSettingsBatchUnsuccessfully",
              "completeQueuedFollowUpUnsuccessfully",
              "recordSettingsReconciliationLoadFailure",
            ],
          },
        ],
        onError: {
          target: "error",
          actions: [
            "completeSettingsBatchUnsuccessfully",
            "completeQueuedFollowUpUnsuccessfully",
            "recordSettingsReconciliationLoadFailure",
          ],
        },
      },
      on: {
        SAVE_SETTINGS: { actions: "queueLatestSettings" },
        FLUSH_SETTINGS: { actions: "joinSettingsFlush" },
        UPLOAD: {
          guard: "hasNoQueuedFollowUp",
          actions: "queueUploadFollowUp",
        },
        GENERATE_PREVIEW: {
          guard: "hasNoQueuedFollowUp",
          actions: "queueGenerationFollowUp",
        },
      },
    },
    uploading: {
      invoke: {
        id: "uploadDraft",
        src: "uploadDraft",
        input: ({ context }) => uploadInputFrom(context),
        onDone: [
          {
            guard: "uploadSucceeded",
            target: "idle",
            actions: ["completeUploadSuccessfully", "adoptUploadedDraft"],
          },
          {
            guard: "uploadRejected",
            target: "idle",
            actions: ["completeUploadUnsuccessfully", "recordUploadRejection"],
          },
          {
            guard: "uploadNeedsReconciliation",
            target: "reconcilingUpload",
            actions: "recordUploadReconciliation",
          },
          {
            target: "idle",
            actions: ["completeUploadUnsuccessfully", "recordUploadFailure"],
          },
        ],
        onError: {
          target: "idle",
          actions: ["completeUploadUnsuccessfully", "recordUploadFailure"],
        },
      },
    },
    reconcilingUpload: {
      invoke: {
        id: "reconcileUpload",
        src: "loadWorkflow",
        onDone: [
          {
            guard: "uploadReconciliationProven",
            target: "idle",
            actions: ["completeUploadSuccessfully", "adoptRecoveredUpload"],
          },
          {
            guard: "loadSucceeded",
            target: "idle",
            actions: ["completeUploadUnsuccessfully", "adoptUnprovenUploadWorkflow"],
          },
          {
            target: "error",
            actions: ["completeUploadUnsuccessfully", "recordUploadReconciliationLoadFailure"],
          },
        ],
        onError: {
          target: "error",
          actions: ["completeUploadUnsuccessfully", "recordUploadReconciliationLoadFailure"],
        },
      },
    },
    generatingPreview: {
      invoke: {
        id: "generatePreview",
        src: "generatePreview",
        input: ({ context }) => {
          if (context.activeGeneration === null) throw new Error("Generation requires a draft");
          return context.activeGeneration.draft;
        },
        onDone: [
          {
            guard: "generationSucceeded",
            target: "idle",
            actions: ["completeGenerationSuccessfully", "adoptGeneratedPreview"],
          },
          {
            guard: "generationMappingRejected",
            target: "idle",
            actions: ["completeGenerationUnsuccessfully", "adoptMappingRejectedDraft"],
          },
          {
            guard: "generationNeedsReconciliation",
            target: "reconcilingGeneration",
            actions: "recordGenerationReconciliation",
          },
          {
            target: "idle",
            actions: ["completeGenerationUnsuccessfully", "recordGenerationFailure"],
          },
        ],
        onError: {
          target: "idle",
          actions: ["completeGenerationUnsuccessfully", "recordGenerationFailure"],
        },
      },
    },
    returningToMap: {
      invoke: {
        id: "returnToMap",
        src: "returnToMap",
        input: ({ context }) => {
          if (context.activeReturn === null) throw new Error("Return requires a preview");
          return context.activeReturn.preview;
        },
        onDone: [
          {
            guard: "returnSucceeded",
            target: "idle",
            actions: ["completeReturnSuccessfully", "adoptReturnedDraft"],
          },
          {
            guard: "returnNeedsReconciliation",
            target: "reconcilingReturn",
            actions: "recordReturnReconciliation",
          },
          {
            target: "idle",
            actions: ["completeReturnUnsuccessfully", "recordReturnFailure"],
          },
        ],
        onError: {
          target: "idle",
          actions: ["completeReturnUnsuccessfully", "recordReturnFailure"],
        },
      },
    },
    revalidatingPreview: {
      invoke: {
        id: "revalidatePreview",
        src: "revalidatePreview",
        input: ({ context }) => {
          if (context.activeRevalidation === null)
            throw new Error("Revalidation requires a preview");
          return context.activeRevalidation.preview;
        },
        onDone: [
          {
            guard: "revalidationSucceeded",
            target: "idle",
            actions: ["completeRevalidationSuccessfully", "adoptRevalidatedPreview"],
          },
          {
            guard: "revalidationNeedsReconciliation",
            target: "reconcilingRevalidation",
            actions: "recordRevalidationReconciliation",
          },
          {
            target: "idle",
            actions: ["completeRevalidationUnsuccessfully", "recordRevalidationFailure"],
          },
        ],
        onError: {
          target: "idle",
          actions: ["completeRevalidationUnsuccessfully", "recordRevalidationFailure"],
        },
      },
    },
    reconcilingGeneration: {
      invoke: {
        id: "reconcileGeneration",
        src: "loadWorkflow",
        onDone: [
          {
            guard: "generationReconciliationProven",
            target: "idle",
            actions: ["completeRecoveredGeneration", "adoptGenerationRediscovery"],
          },
          {
            guard: "loadSucceeded",
            target: "idle",
            actions: ["completeGenerationUnsuccessfully", "adoptUnprovenGenerationWorkflow"],
          },
          {
            target: "error",
            actions: [
              "completeGenerationUnsuccessfully",
              "recordGenerationReconciliationLoadFailure",
            ],
          },
        ],
        onError: {
          target: "error",
          actions: [
            "completeGenerationUnsuccessfully",
            "recordGenerationReconciliationLoadFailure",
          ],
        },
      },
    },
    reconcilingReturn: {
      invoke: {
        id: "reconcileReturn",
        src: "loadWorkflow",
        onDone: [
          {
            guard: "returnReconciliationProven",
            target: "idle",
            actions: ["completeReturnSuccessfully", "adoptReturnRediscovery"],
          },
          {
            guard: "loadSucceeded",
            target: "idle",
            actions: ["completeReturnUnsuccessfully", "adoptUnprovenReturnWorkflow"],
          },
          {
            target: "error",
            actions: ["completeReturnUnsuccessfully", "recordReturnReconciliationLoadFailure"],
          },
        ],
        onError: {
          target: "error",
          actions: ["completeReturnUnsuccessfully", "recordReturnReconciliationLoadFailure"],
        },
      },
    },
    reconcilingRevalidation: {
      invoke: {
        id: "reconcileRevalidation",
        src: "loadWorkflow",
        onDone: [
          {
            guard: "revalidationReconciliationProven",
            target: "idle",
            actions: ["completeRecoveredRevalidation", "adoptRevalidationRediscovery"],
          },
          {
            guard: "loadSucceeded",
            target: "idle",
            actions: ["completeRevalidationUnsuccessfully", "adoptUnprovenRevalidationWorkflow"],
          },
          {
            target: "error",
            actions: [
              "completeRevalidationUnsuccessfully",
              "recordRevalidationReconciliationLoadFailure",
            ],
          },
        ],
        onError: {
          target: "error",
          actions: [
            "completeRevalidationUnsuccessfully",
            "recordRevalidationReconciliationLoadFailure",
          ],
        },
      },
    },
    preparingConfirmation: {
      invoke: {
        id: "prepareConfirmation",
        src: "prepareConfirmation",
        input: ({ context }) => {
          if (context.workflow?.kind !== "preview") {
            throw new Error("Confirmation preparation requires a preview");
          }
          return { previewId: context.workflow.preview.id, etag: context.workflow.preview.etag };
        },
        onDone: {
          target: "confirming",
          actions: "adoptPreparedConfirmation",
        },
        onError: {
          target: "idle",
          actions: ["completeConfirmationUnsuccessfully", "recordConfirmationPreparationFailure"],
        },
      },
    },
    confirming: {
      invoke: {
        id: "confirmPreview",
        src: "confirmPreview",
        input: ({ context }) => {
          if (context.pendingConfirmation === null) {
            throw new Error("Confirmation requires a pending tuple");
          }
          return context.pendingConfirmation;
        },
        onDone: [
          {
            guard: "confirmationSucceeded",
            target: "idle",
            actions: [
              "completeConfirmationSuccessfully",
              "clearPendingConfirmationStorage",
              "adoptConfirmationSuccess",
            ],
          },
          {
            guard: "confirmationIndeterminate",
            target: "idle",
            actions: ["completeConfirmationUnsuccessfully", "recordIndeterminateConfirmation"],
          },
          {
            guard: "confirmationNeedsRediscovery",
            target: "reconcilingConfirmation",
            actions: [
              "completeConfirmationUnsuccessfully",
              "clearPendingConfirmationStorage",
              "prepareConfirmationRediscovery",
            ],
          },
          {
            target: "idle",
            actions: [
              "completeConfirmationUnsuccessfully",
              "clearPendingConfirmationStorage",
              "recordDefinitiveConfirmationFailure",
            ],
          },
        ],
        onError: {
          target: "idle",
          actions: ["completeConfirmationUnsuccessfully", "recordIndeterminateConfirmation"],
        },
      },
    },
    reconcilingConfirmation: {
      invoke: {
        id: "reconcileConfirmation",
        src: "loadWorkflow",
        onDone: [
          {
            guard: "loadSucceeded",
            target: "idle",
            actions: "adoptConfirmationRediscovery",
          },
          {
            target: "error",
            actions: "recordConfirmationRediscoveryFailure",
          },
        ],
        onError: {
          target: "error",
          actions: "recordConfirmationRediscoveryFailure",
        },
      },
    },
    error: {},
  },
  on: {
    RELOAD: {
      target: ".loading",
      reenter: true,
      actions: ["supersedeCommands", "captureReload"],
    },
    UPLOAD: { actions: "rejectCommand" },
    SAVE_SETTINGS: { actions: "rejectCommand" },
    FLUSH_SETTINGS: { actions: "rejectCommand" },
    GENERATE_PREVIEW: { actions: "rejectCommand" },
    RETURN_TO_MAP: { actions: "rejectCommand" },
    REVALIDATE: { actions: "rejectCommand" },
    CONFIRM: { actions: "rejectCommand" },
    REPLAY_PENDING_CONFIRMATION: { actions: "rejectCommand" },
  },
});

export function provideUserImportMachine(services: UserImportMachineServices) {
  return userImportMachine.provide({
    actors: {
      loadWorkflow: fromPromise(services.load),
      saveSettings: fromPromise(({ input }) => services.saveSettings(input.draft, input.settings)),
      uploadDraft: fromPromise(({ input }) =>
        services.upload(input.file, input.firstRow, input.inheritFrom),
      ),
      generatePreview: fromPromise(({ input }) => services.generatePreview(input)),
      returnToMap: fromPromise(({ input }) => services.returnToMap(input)),
      revalidatePreview: fromPromise(({ input }) => services.revalidate(input)),
      prepareConfirmation: fromPromise(({ input }) => {
        const pending = {
          previewId: input.previewId,
          etag: input.etag,
          idempotencyKey: services.createIdempotencyKey(),
        };
        services.savePendingConfirmation(pending);
        return Promise.resolve(pending);
      }),
      confirmPreview: fromPromise(({ input }) => services.confirm(input)),
    },
    actions: {
      clearPendingConfirmationStorage: () => {
        try {
          services.clearPendingConfirmation();
        } catch {
          // Cleanup cannot retract an authoritative server outcome.
        }
      },
    },
  });
}

type UserImportMachineSnapshot = SnapshotFrom<typeof userImportMachine>;

export function selectWorkflowState(snapshot: UserImportMachineSnapshot): UserImportWorkflowState {
  if (snapshot.matches("loading")) return { status: "loading" };
  if (snapshot.matches("error")) return { status: "error", workflow: snapshot.context.workflow };
  const workflow = snapshot.context.workflow;
  if (workflow === null || workflow.kind === "empty") return { status: "empty" };
  return workflow.kind === "draft"
    ? { status: "draft", draft: workflow.draft }
    : { status: "preview", preview: workflow.preview };
}

export function selectMutation(snapshot: UserImportMachineSnapshot): UserImportMutationStatus {
  if (snapshot.matches("savingSettings") || snapshot.matches("reconcilingSettings"))
    return "saving";
  if (snapshot.matches("uploading") || snapshot.matches("reconcilingUpload")) return "uploading";
  if (
    snapshot.matches("generatingPreview") ||
    snapshot.matches("returningToMap") ||
    snapshot.matches("reconcilingGeneration") ||
    snapshot.matches("reconcilingReturn")
  ) {
    return "generating";
  }
  if (snapshot.matches("revalidatingPreview") || snapshot.matches("reconcilingRevalidation")) {
    return "revalidating";
  }
  if (
    snapshot.matches("preparingConfirmation") ||
    snapshot.matches("confirming") ||
    snapshot.matches("reconcilingConfirmation")
  ) {
    return "confirming";
  }
  return "idle";
}

export function selectError(snapshot: UserImportMachineSnapshot): UserImportWorkflowError {
  return snapshot.context.error;
}

export function selectUploadIssues(snapshot: UserImportMachineSnapshot): UserImportIssue[] {
  return snapshot.context.uploadIssues;
}

export function selectReconciliationKey(snapshot: UserImportMachineSnapshot): number {
  return snapshot.context.reconciliationKey;
}

export function selectConfirmationResult(
  snapshot: UserImportMachineSnapshot,
): UserImportConfirmationResult | null {
  return snapshot.context.confirmationResult;
}
