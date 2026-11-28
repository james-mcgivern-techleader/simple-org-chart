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
};

type LoadResult = Awaited<ReturnType<UserImportMachineServices["load"]>>;
type SaveResult = Awaited<ReturnType<UserImportMachineServices["saveSettings"]>>;

type SaveInput = {
  draft: UserImportDraft;
  settings: UserImportDraftSettings;
};

function loadResultFrom(event: unknown): LoadResult {
  return (event as { output: LoadResult }).output;
}

function saveResultFrom(event: unknown): SaveResult {
  return (event as { output: SaveResult }).output;
}

function saveInputFrom(context: UserImportMachineContext): SaveInput {
  if (context.activeSettings === null) throw new Error("Settings state requires an active save");
  return { draft: context.activeSettings.draft, settings: context.activeSettings.settings };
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
  },
  guards: {
    loadSucceeded: ({ event }) => loadResultFrom(event).status === "success",
    canSaveSettings: ({ context }) =>
      context.pendingConfirmation === null && context.workflow?.kind === "draft",
    saveSucceededWithQueuedSettings: ({ context, event }) =>
      saveResultFrom(event).status === "success" && context.queuedSettings !== null,
    saveSucceeded: ({ event }) => saveResultFrom(event).status === "success",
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
  },
  actions: {
    rejectCommand: ({ event }) => {
      if (event.type !== "RELOAD") rejectCommand(event);
    },
    supersedeCommands: ({ context }) => {
      context.activeReload?.complete(false);
      for (const command of context.settingsWaiters) command.complete(false);
    },
    captureReload: assign({
      activeReload: ({ event }) => (event.type === "RELOAD" ? event.command : null),
      activeSettings: null,
      queuedSettings: null,
      settingsWaiters: () => [],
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
      reconciliationKey: ({ context }) => context.reconciliationKey + 1,
      error: "failure",
    }),
    recordSettingsReconciliationLoadFailure: assign({
      activeSettings: null,
      queuedSettings: null,
      settingsWaiters: () => [],
      error: "failure",
    }),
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
            actions: ["completeSettingsBatchUnsuccessfully", "recordSettingsFailure"],
          },
        ],
        onError: {
          target: "idle",
          actions: ["completeSettingsBatchUnsuccessfully", "recordSettingsFailure"],
        },
      },
      on: {
        SAVE_SETTINGS: { actions: "queueLatestSettings" },
        FLUSH_SETTINGS: { actions: "joinSettingsFlush" },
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
            guard: "settingsReconciliationProven",
            target: "idle",
            actions: ["completeSettingsBatchSuccessfully", "adoptReconciledWorkflowAndClearBatch"],
          },
          {
            guard: "loadSucceeded",
            target: "idle",
            actions: ["completeSettingsBatchUnsuccessfully", "adoptUnprovenSettingsWorkflow"],
          },
          {
            target: "error",
            actions: [
              "completeSettingsBatchUnsuccessfully",
              "recordSettingsReconciliationLoadFailure",
            ],
          },
        ],
        onError: {
          target: "error",
          actions: [
            "completeSettingsBatchUnsuccessfully",
            "recordSettingsReconciliationLoadFailure",
          ],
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
  return snapshot.matches("savingSettings") ? "saving" : "idle";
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
