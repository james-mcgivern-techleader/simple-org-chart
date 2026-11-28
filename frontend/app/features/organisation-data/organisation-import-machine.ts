import { assign, fromPromise, setup, type SnapshotFrom } from "xstate";

import type {
  confirmOrganisationImportPreview,
  createOrganisationImportDraft,
  generateOrganisationImportPreview,
  loadOrganisationImportWorkflow,
  revalidateOrganisationImportPreview,
  returnOrganisationPreviewToDraft,
  updateOrganisationImportResolutions,
} from "./api";
import type {
  OrganisationExistingEmailStrategy,
  OrganisationImportConfirmationResult,
  OrganisationImportDraft,
  OrganisationImportIssue,
  OrganisationImportPreview,
  OrganisationImportWorkflow,
  TeamColourDecision,
} from "./model";
import type { PendingOrganisationImportConfirmation } from "./pending-confirmation";

export type OrganisationImportWorkflowState =
  | { status: "loading" }
  | { status: "empty" }
  | { status: "draft"; draft: OrganisationImportDraft }
  | { status: "preview"; preview: OrganisationImportPreview }
  | { status: "error"; workflow: OrganisationImportWorkflow | null };

export type OrganisationImportMutationStatus =
  "idle" | "uploading" | "saving" | "generating" | "revalidating" | "confirming";

export type OrganisationImportWorkflowError =
  "failure" | "upload-rejected" | "draft-invalid" | "draft-changed" | null;

export type OrganisationImportMachineServices = {
  load: () => ReturnType<typeof loadOrganisationImportWorkflow>;
  upload: (
    file: File,
    strategy: OrganisationExistingEmailStrategy,
  ) => ReturnType<typeof createOrganisationImportDraft>;
  saveResolutions: (
    draft: OrganisationImportDraft,
    strategy: OrganisationExistingEmailStrategy,
    decisions: TeamColourDecision[],
  ) => ReturnType<typeof updateOrganisationImportResolutions>;
  generatePreview: (
    draft: OrganisationImportDraft,
  ) => ReturnType<typeof generateOrganisationImportPreview>;
  returnToDraft: (
    preview: OrganisationImportPreview,
  ) => ReturnType<typeof returnOrganisationPreviewToDraft>;
  revalidate: (
    preview: OrganisationImportPreview,
  ) => ReturnType<typeof revalidateOrganisationImportPreview>;
  confirm: (
    pending: PendingOrganisationImportConfirmation,
  ) => ReturnType<typeof confirmOrganisationImportPreview>;
  loadPendingConfirmation: () => PendingOrganisationImportConfirmation | null;
  savePendingConfirmation: (pending: PendingOrganisationImportConfirmation) => void;
  clearPendingConfirmation: () => void;
  loadConfirmationResult: () => OrganisationImportConfirmationResult | null;
  saveConfirmationResult: (result: OrganisationImportConfirmationResult) => void;
  clearConfirmationResult: () => void;
  createIdempotencyKey: () => string;
};

export type OrganisationImportCommand<T> = {
  id: number;
  complete: (value: T) => void;
};

export type OrganisationImportMachineEvent =
  | { type: "RELOAD"; command: OrganisationImportCommand<boolean> }
  | {
      type: "UPLOAD";
      file: File;
      strategy: OrganisationExistingEmailStrategy;
      command: OrganisationImportCommand<boolean>;
    }
  | {
      type: "SAVE_RESOLUTIONS";
      strategy: OrganisationExistingEmailStrategy;
      decisions: TeamColourDecision[];
      command: OrganisationImportCommand<boolean>;
    }
  | {
      type: "GENERATE_PREVIEW";
      command: OrganisationImportCommand<OrganisationImportPreview | null>;
    }
  | {
      type: "RETURN_TO_DRAFT";
      command: OrganisationImportCommand<OrganisationImportDraft | null>;
    }
  | {
      type: "REVALIDATE";
      command: OrganisationImportCommand<Exclude<
        OrganisationImportWorkflow,
        { kind: "empty" }
      > | null>;
    }
  | { type: "CONFIRM"; command: OrganisationImportCommand<boolean> }
  | {
      type: "REPLAY_PENDING_CONFIRMATION";
      command: OrganisationImportCommand<boolean>;
    };

type LoadResult = Awaited<ReturnType<OrganisationImportMachineServices["load"]>>;
type UploadResult = Awaited<ReturnType<OrganisationImportMachineServices["upload"]>>;
type SaveResult = Awaited<ReturnType<OrganisationImportMachineServices["saveResolutions"]>>;

type UploadInput = {
  file: File;
  strategy: OrganisationExistingEmailStrategy;
};

type ActiveUpload = UploadInput & {
  command: OrganisationImportCommand<boolean>;
  origin: OrganisationImportWorkflow | null;
  reconciliation: "changed" | "indeterminate" | null;
};

type SaveInput = {
  draft: OrganisationImportDraft;
  strategy: OrganisationExistingEmailStrategy;
  decisions: TeamColourDecision[];
};

type ActiveSave = SaveInput & {
  command: OrganisationImportCommand<boolean>;
  reconciliation: "changed" | "indeterminate" | null;
};

type OrganisationImportMachineInput = {
  pendingConfirmation: PendingOrganisationImportConfirmation | null;
};

type OrganisationImportMachineContext = {
  workflow: OrganisationImportWorkflow | null;
  error: OrganisationImportWorkflowError;
  uploadIssues: OrganisationImportIssue[];
  confirmationResult: OrganisationImportConfirmationResult | null;
  pendingConfirmation: PendingOrganisationImportConfirmation | null;
  activeReload: OrganisationImportCommand<boolean> | null;
  activeUpload: ActiveUpload | null;
  activeSave: ActiveSave | null;
};

function rejectCommand(event: Exclude<OrganisationImportMachineEvent, { type: "RELOAD" }>) {
  switch (event.type) {
    case "GENERATE_PREVIEW":
    case "RETURN_TO_DRAFT":
    case "REVALIDATE":
      event.command.complete(null);
      return;
    default:
      event.command.complete(false);
  }
}

function loadResultFrom(event: unknown): LoadResult {
  return (event as { output: LoadResult }).output;
}

function uploadResultFrom(event: unknown): UploadResult {
  return (event as { output: UploadResult }).output;
}

function saveResultFrom(event: unknown): SaveResult {
  return (event as { output: SaveResult }).output;
}

function uploadInputFrom(context: OrganisationImportMachineContext): UploadInput {
  if (context.activeUpload === null) throw new Error("Upload state requires an active command");
  return { file: context.activeUpload.file, strategy: context.activeUpload.strategy };
}

function provesUpload(
  operation: ActiveUpload | null,
  workflow: OrganisationImportWorkflow,
): boolean {
  if (operation?.reconciliation !== "indeterminate" || workflow.kind !== "draft") return false;
  return operation.origin?.kind !== "draft" || operation.origin.draft.id !== workflow.draft.id;
}

function saveInputFrom(context: OrganisationImportMachineContext): SaveInput {
  if (context.activeSave === null) throw new Error("Save state requires an active command");
  const { draft, strategy, decisions } = context.activeSave;
  return { draft, strategy, decisions };
}

function sameDecisions(left: TeamColourDecision[], right: TeamColourDecision[]): boolean {
  const tally = (decisions: TeamColourDecision[]) => {
    const result = new Map<string, number>();
    for (const item of decisions) {
      const key = JSON.stringify([
        item.teamName,
        item.currentColour,
        item.importedColour,
        item.resolution,
      ]);
      result.set(key, (result.get(key) ?? 0) + 1);
    }
    return result;
  };
  const expected = tally(left);
  const actual = tally(right);
  return (
    left.length === right.length && [...expected].every(([key, count]) => actual.get(key) === count)
  );
}

function provesSave(operation: ActiveSave | null, workflow: OrganisationImportWorkflow): boolean {
  if (operation?.reconciliation !== "indeterminate" || workflow.kind !== "draft") return false;
  const saved = workflow.draft;
  return (
    saved.id === operation.draft.id &&
    saved.etag !== operation.draft.etag &&
    saved.existingEmailStrategy === operation.strategy &&
    sameDecisions(saved.teamColourDecisions, operation.decisions)
  );
}

const machineSetup = setup({
  types: {} as {
    context: OrganisationImportMachineContext;
    events: OrganisationImportMachineEvent;
    input: OrganisationImportMachineInput;
  },
  actors: {
    loadWorkflow: fromPromise<LoadResult>(async () => ({ status: "failure" })),
    uploadDraft: fromPromise<UploadResult, UploadInput>(async () => ({ status: "failure" })),
    saveResolutions: fromPromise<SaveResult, SaveInput>(async () => ({ status: "failure" })),
  },
  guards: {
    loadSucceeded: ({ event }) => loadResultFrom(event).status === "success",
    canUpload: ({ context }) => context.pendingConfirmation === null,
    uploadSucceeded: ({ event }) => uploadResultFrom(event).status === "success",
    uploadRejected: ({ event }) => uploadResultFrom(event).status === "upload-rejected",
    uploadNeedsReconciliation: ({ event }) => {
      const status = uploadResultFrom(event).status;
      return status === "changed" || status === "indeterminate";
    },
    uploadReconciliationProven: ({ context, event }) => {
      const result = loadResultFrom(event);
      return result.status === "success" && provesUpload(context.activeUpload, result.workflow);
    },
    canSaveResolutions: ({ context }) =>
      context.pendingConfirmation === null && context.workflow?.kind === "draft",
    saveSucceeded: ({ event }) => saveResultFrom(event).status === "success",
    saveNeedsReconciliation: ({ event }) => {
      const status = saveResultFrom(event).status;
      return status === "changed" || status === "indeterminate";
    },
    saveReconciliationProven: ({ context, event }) => {
      const result = loadResultFrom(event);
      return result.status === "success" && provesSave(context.activeSave, result.workflow);
    },
  },
  actions: {
    rejectCommand: ({ event }) => {
      if (event.type !== "RELOAD") rejectCommand(event);
    },
    completeReloadSuccessfully: ({ context }) => context.activeReload?.complete(true),
    completeReloadUnsuccessfully: ({ context }) => context.activeReload?.complete(false),
    completeUploadSuccessfully: ({ context }) => context.activeUpload?.command.complete(true),
    completeUploadUnsuccessfully: ({ context }) => context.activeUpload?.command.complete(false),
    completeSaveSuccessfully: ({ context }) => context.activeSave?.command.complete(true),
    completeSaveUnsuccessfully: ({ context }) => context.activeSave?.command.complete(false),
    completeReconciliationUnsuccessfully: ({ context }) => {
      context.activeUpload?.command.complete(false);
      context.activeSave?.command.complete(false);
    },
    supersedeCommands: ({ context }) => {
      context.activeReload?.complete(false);
      context.activeUpload?.command.complete(false);
      context.activeSave?.command.complete(false);
    },
    captureReload: assign({
      activeReload: ({ event }) => (event.type === "RELOAD" ? event.command : null),
      activeUpload: null,
      activeSave: null,
      error: null,
    }),
    captureUpload: assign({
      activeUpload: ({ context, event }) =>
        event.type === "UPLOAD"
          ? {
              file: event.file,
              strategy: event.strategy,
              command: event.command,
              origin: context.workflow,
              reconciliation: null,
            }
          : null,
      error: null,
      uploadIssues: [],
    }),
    captureSave: assign({
      activeSave: ({ context, event }) =>
        event.type === "SAVE_RESOLUTIONS" && context.workflow?.kind === "draft"
          ? {
              draft: context.workflow.draft,
              strategy: event.strategy,
              decisions: event.decisions,
              command: event.command,
              reconciliation: null,
            }
          : null,
      error: null,
    }),
    adoptLoadedWorkflow: assign({
      workflow: ({ event }) => {
        const result = loadResultFrom(event);
        return result.status === "success" ? result.workflow : null;
      },
      error: null,
      activeReload: null,
    }),
    recordLoadFailure: assign({
      error: "failure",
      activeReload: null,
    }),
    adoptUploadedDraft: assign({
      workflow: ({ event }) => {
        const result = uploadResultFrom(event);
        return result.status === "success" ? { kind: "draft", draft: result.draft } : null;
      },
      error: null,
      uploadIssues: [],
      activeUpload: null,
    }),
    recordUploadRejection: assign({
      uploadIssues: ({ event }) => {
        const result = uploadResultFrom(event);
        return result.status === "upload-rejected" ? result.issues : [];
      },
      error: "upload-rejected",
      activeUpload: null,
    }),
    prepareUploadReconciliation: assign({
      activeUpload: ({ context, event }) => {
        const result = uploadResultFrom(event);
        if (
          context.activeUpload === null ||
          (result.status !== "changed" && result.status !== "indeterminate")
        ) {
          return null;
        }
        return { ...context.activeUpload, reconciliation: result.status };
      },
    }),
    recordUploadFailure: assign({
      error: "failure",
      activeUpload: null,
    }),
    adoptSavedDraft: assign({
      workflow: ({ event }) => {
        const result = saveResultFrom(event);
        return result.status === "success" ? { kind: "draft", draft: result.draft } : null;
      },
      error: null,
      activeSave: null,
    }),
    prepareSaveReconciliation: assign({
      activeSave: ({ context, event }) => {
        const result = saveResultFrom(event);
        if (
          context.activeSave === null ||
          (result.status !== "changed" && result.status !== "indeterminate")
        ) {
          return null;
        }
        return { ...context.activeSave, reconciliation: result.status };
      },
    }),
    recordSaveFailure: assign({
      error: "failure",
      activeSave: null,
    }),
    adoptProvenReconciliation: assign({
      workflow: ({ event }) => {
        const result = loadResultFrom(event);
        return result.status === "success" ? result.workflow : null;
      },
      error: null,
      activeUpload: null,
      activeSave: null,
    }),
    adoptUncreditedReconciliation: assign({
      workflow: ({ event }) => {
        const result = loadResultFrom(event);
        return result.status === "success" ? result.workflow : null;
      },
      error: "failure",
      activeUpload: null,
      activeSave: null,
    }),
    recordReconciliationFailure: assign({
      error: "failure",
      activeUpload: null,
      activeSave: null,
    }),
  },
});

export const organisationImportMachine = machineSetup.createMachine({
  id: "organisationImport",
  initial: "loading",
  context: ({ input }) => ({
    workflow: null,
    error: null,
    uploadIssues: [],
    confirmationResult: null,
    pendingConfirmation: input.pendingConfirmation,
    activeReload: null,
    activeUpload: null,
    activeSave: null,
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
        UPLOAD: {
          guard: "canUpload",
          target: "uploading",
          actions: "captureUpload",
        },
        SAVE_RESOLUTIONS: {
          guard: "canSaveResolutions",
          target: "savingResolutions",
          actions: "captureSave",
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
            target: "reconciling",
            actions: "prepareUploadReconciliation",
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
    savingResolutions: {
      invoke: {
        id: "saveResolutions",
        src: "saveResolutions",
        input: ({ context }) => saveInputFrom(context),
        onDone: [
          {
            guard: "saveSucceeded",
            target: "idle",
            actions: ["completeSaveSuccessfully", "adoptSavedDraft"],
          },
          {
            guard: "saveNeedsReconciliation",
            target: "reconciling",
            actions: "prepareSaveReconciliation",
          },
          {
            target: "idle",
            actions: ["completeSaveUnsuccessfully", "recordSaveFailure"],
          },
        ],
        onError: {
          target: "idle",
          actions: ["completeSaveUnsuccessfully", "recordSaveFailure"],
        },
      },
    },
    reconciling: {
      invoke: {
        id: "reconcileWorkflow",
        src: "loadWorkflow",
        onDone: [
          {
            guard: "uploadReconciliationProven",
            target: "idle",
            actions: ["completeUploadSuccessfully", "adoptProvenReconciliation"],
          },
          {
            guard: "saveReconciliationProven",
            target: "idle",
            actions: ["completeSaveSuccessfully", "adoptProvenReconciliation"],
          },
          {
            guard: "loadSucceeded",
            target: "idle",
            actions: ["completeReconciliationUnsuccessfully", "adoptUncreditedReconciliation"],
          },
          {
            target: "error",
            actions: ["completeReconciliationUnsuccessfully", "recordReconciliationFailure"],
          },
        ],
        onError: {
          target: "error",
          actions: ["completeReconciliationUnsuccessfully", "recordReconciliationFailure"],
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
    SAVE_RESOLUTIONS: { actions: "rejectCommand" },
    GENERATE_PREVIEW: { actions: "rejectCommand" },
    RETURN_TO_DRAFT: { actions: "rejectCommand" },
    REVALIDATE: { actions: "rejectCommand" },
    CONFIRM: { actions: "rejectCommand" },
    REPLAY_PENDING_CONFIRMATION: { actions: "rejectCommand" },
  },
});

export function provideOrganisationImportMachine(services: OrganisationImportMachineServices) {
  return organisationImportMachine.provide({
    actors: {
      loadWorkflow: fromPromise(services.load),
      uploadDraft: fromPromise(({ input }) => services.upload(input.file, input.strategy)),
      saveResolutions: fromPromise(({ input }) =>
        services.saveResolutions(input.draft, input.strategy, input.decisions),
      ),
    },
  });
}

type OrganisationImportMachineSnapshot = SnapshotFrom<typeof organisationImportMachine>;

export function selectWorkflowState(
  snapshot: OrganisationImportMachineSnapshot,
): OrganisationImportWorkflowState {
  if (snapshot.matches("loading")) return { status: "loading" };
  if (snapshot.matches("error")) return { status: "error", workflow: snapshot.context.workflow };
  const workflow = snapshot.context.workflow;
  if (workflow === null || workflow.kind === "empty") return { status: "empty" };
  return workflow.kind === "draft"
    ? { status: "draft", draft: workflow.draft }
    : { status: "preview", preview: workflow.preview };
}

export function selectMutation(
  snapshot: OrganisationImportMachineSnapshot,
): OrganisationImportMutationStatus {
  if (snapshot.matches("uploading")) return "uploading";
  if (snapshot.matches("reconciling")) {
    return snapshot.context.activeSave === null ? "uploading" : "saving";
  }
  if (snapshot.matches("savingResolutions")) return "saving";
  return "idle";
}

export function selectError(
  snapshot: OrganisationImportMachineSnapshot,
): OrganisationImportWorkflowError {
  return snapshot.context.error;
}

export function selectUploadIssues(
  snapshot: OrganisationImportMachineSnapshot,
): OrganisationImportIssue[] {
  return snapshot.context.uploadIssues;
}

export function selectConfirmationResult(
  snapshot: OrganisationImportMachineSnapshot,
): OrganisationImportConfirmationResult | null {
  return snapshot.context.confirmationResult;
}
