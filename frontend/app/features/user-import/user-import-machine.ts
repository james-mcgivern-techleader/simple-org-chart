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
};

type LoadResult = Awaited<ReturnType<UserImportMachineServices["load"]>>;

function loadResultFrom(event: unknown): LoadResult {
  return (event as { output: LoadResult }).output;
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
  },
  guards: {
    loadSucceeded: ({ event }) => loadResultFrom(event).status === "success",
  },
  actions: {
    rejectCommand: ({ event }) => {
      if (event.type !== "RELOAD") rejectCommand(event);
    },
    supersedeReload: ({ context }) => context.activeReload?.complete(false),
    captureReload: assign({
      activeReload: ({ event }) => (event.type === "RELOAD" ? event.command : null),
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
    idle: {},
    error: {},
  },
  on: {
    RELOAD: {
      target: ".loading",
      reenter: true,
      actions: ["supersedeReload", "captureReload"],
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
  void snapshot;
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
