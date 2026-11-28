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
type GenerateResult = Awaited<ReturnType<OrganisationImportMachineServices["generatePreview"]>>;
type ReturnResult = Awaited<ReturnType<OrganisationImportMachineServices["returnToDraft"]>>;
type RevalidateResult = Awaited<ReturnType<OrganisationImportMachineServices["revalidate"]>>;
type ConfirmationResult = Awaited<ReturnType<OrganisationImportMachineServices["confirm"]>>;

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

type GenerateInput = {
  draft: OrganisationImportDraft;
};

type ActiveGeneration = GenerateInput & {
  command: OrganisationImportCommand<OrganisationImportPreview | null>;
  reconciliation: "changed" | "indeterminate" | null;
};

type PreviewInput = {
  preview: OrganisationImportPreview;
};

type ActiveReturn = PreviewInput & {
  command: OrganisationImportCommand<OrganisationImportDraft | null>;
  reconciliation: "changed" | "indeterminate" | null;
};

type ActiveRevalidation = PreviewInput & {
  command: OrganisationImportCommand<Exclude<OrganisationImportWorkflow, { kind: "empty" }> | null>;
  reconciliation: "changed" | "indeterminate" | null;
};

type ActiveConfirmation = {
  command: OrganisationImportCommand<boolean>;
};

type ConfirmationPreparationInput = {
  previewId: string;
  etag: string;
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
  activeGeneration: ActiveGeneration | null;
  activeReturn: ActiveReturn | null;
  activeRevalidation: ActiveRevalidation | null;
  activeConfirmation: ActiveConfirmation | null;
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

function generationInputFrom(context: OrganisationImportMachineContext): GenerateInput {
  if (context.activeGeneration === null) {
    throw new Error("Preview generation state requires an active command");
  }
  return { draft: context.activeGeneration.draft };
}

function provesGeneration(
  operation: ActiveGeneration | null,
  workflow: OrganisationImportWorkflow,
): boolean {
  return operation?.reconciliation === "indeterminate" && workflow.kind === "preview";
}

function generationFoundUnchangedOrigin(
  operation: ActiveGeneration | null,
  workflow: OrganisationImportWorkflow,
): boolean {
  return (
    operation?.reconciliation === "changed" &&
    workflow.kind === "draft" &&
    workflow.draft.id === operation.draft.id &&
    workflow.draft.etag === operation.draft.etag
  );
}

function returnInputFrom(context: OrganisationImportMachineContext): PreviewInput {
  if (context.activeReturn === null) throw new Error("Return state requires an active command");
  return { preview: context.activeReturn.preview };
}

function revalidationInputFrom(context: OrganisationImportMachineContext): PreviewInput {
  if (context.activeRevalidation === null) {
    throw new Error("Revalidation state requires an active command");
  }
  return { preview: context.activeRevalidation.preview };
}

function provesReturn(
  operation: ActiveReturn | null,
  workflow: OrganisationImportWorkflow,
): boolean {
  return operation?.reconciliation === "indeterminate" && workflow.kind === "draft";
}

function provesRevalidation(
  operation: ActiveRevalidation | null,
  workflow: OrganisationImportWorkflow,
): boolean {
  if (operation?.reconciliation !== "indeterminate") return false;
  return (
    workflow.kind === "draft" ||
    (workflow.kind === "preview" && workflow.preview.id !== operation.preview.id)
  );
}

function confirmationInputFrom(
  context: OrganisationImportMachineContext,
): PendingOrganisationImportConfirmation {
  if (context.pendingConfirmation === null) {
    throw new Error("Confirmation state requires a pending tuple");
  }
  return context.pendingConfirmation;
}

function confirmationPreparationInputFrom(
  context: OrganisationImportMachineContext,
): ConfirmationPreparationInput {
  if (context.workflow?.kind !== "preview") {
    throw new Error("Confirmation preparation requires a preview");
  }
  return { previewId: context.workflow.preview.id, etag: context.workflow.preview.etag };
}

function pendingConfirmationFrom(event: unknown): PendingOrganisationImportConfirmation {
  return (event as { output: PendingOrganisationImportConfirmation }).output;
}

function canConfirmPreview(context: OrganisationImportMachineContext): boolean {
  const workflow = context.workflow;
  if (context.confirmationResult !== null || workflow?.kind !== "preview") return false;
  const candidate = workflow.preview;
  return candidate.valid && !candidate.stale && !candidate.confirmed && candidate.confirmable;
}

function confirmationIsSuperseded(
  workflow: OrganisationImportWorkflow | null,
  result: OrganisationImportConfirmationResult | null,
): boolean {
  if (workflow === null || result === null) return false;
  return (
    workflow.kind === "draft" ||
    (workflow.kind === "preview" && workflow.preview.id !== result.previewId)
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
    generatePreview: fromPromise<GenerateResult, GenerateInput>(async () => ({
      status: "failure",
    })),
    returnToDraft: fromPromise<ReturnResult, PreviewInput>(async () => ({ status: "failure" })),
    revalidatePreview: fromPromise<RevalidateResult, PreviewInput>(async () => ({
      status: "failure",
    })),
    confirmPreview: fromPromise<ConfirmationResult, PendingOrganisationImportConfirmation>(
      async () => ({ status: "failure", indeterminate: false }),
    ),
    prepareConfirmation: fromPromise<
      PendingOrganisationImportConfirmation,
      ConfirmationPreparationInput
    >(async () => {
      throw new Error("Confirmation preparation service is not provided");
    }),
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
    canGeneratePreview: ({ context }) =>
      context.pendingConfirmation === null && context.workflow?.kind === "draft",
    generationSucceeded: ({ event }) => generateResultFrom(event).status === "success",
    generationDraftInvalid: ({ event }) => generateResultFrom(event).status === "draft-invalid",
    generationNeedsReconciliation: ({ event }) => {
      const status = generateResultFrom(event).status;
      return status === "changed" || status === "indeterminate";
    },
    generationReconciliationProven: ({ context, event }) => {
      const result = loadResultFrom(event);
      return (
        result.status === "success" && provesGeneration(context.activeGeneration, result.workflow)
      );
    },
    generationFoundUnchangedOrigin: ({ context, event }) => {
      const result = loadResultFrom(event);
      return (
        result.status === "success" &&
        generationFoundUnchangedOrigin(context.activeGeneration, result.workflow)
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
      return result.status === "success" && provesReturn(context.activeReturn, result.workflow);
    },
    revalidationSucceeded: ({ event }) => revalidateResultFrom(event).status === "success",
    revalidationNeedsReconciliation: ({ event }) => {
      const status = revalidateResultFrom(event).status;
      return status === "changed" || status === "indeterminate";
    },
    revalidationReconciliationProven: ({ context, event }) => {
      const result = loadResultFrom(event);
      return (
        result.status === "success" &&
        provesRevalidation(context.activeRevalidation, result.workflow)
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
    completeReloadSuccessfully: ({ context }) => context.activeReload?.complete(true),
    completeReloadUnsuccessfully: ({ context }) => context.activeReload?.complete(false),
    completeUploadSuccessfully: ({ context }) => context.activeUpload?.command.complete(true),
    completeUploadUnsuccessfully: ({ context }) => context.activeUpload?.command.complete(false),
    completeSaveSuccessfully: ({ context }) => context.activeSave?.command.complete(true),
    completeSaveUnsuccessfully: ({ context }) => context.activeSave?.command.complete(false),
    completeGenerationSuccessfully: ({ context, event }) => {
      const result = generateResultFrom(event);
      if (result.status === "success") context.activeGeneration?.command.complete(result.preview);
    },
    completeRecoveredGeneration: ({ context, event }) => {
      const result = loadResultFrom(event);
      if (result.status === "success" && result.workflow.kind === "preview") {
        context.activeGeneration?.command.complete(result.workflow.preview);
      }
    },
    completeGenerationUnsuccessfully: ({ context }) =>
      context.activeGeneration?.command.complete(null),
    completeReturnSuccessfully: ({ context, event }) => {
      const result = returnResultFrom(event);
      if (result.status === "success") context.activeReturn?.command.complete(result.draft);
    },
    completeRecoveredReturn: ({ context, event }) => {
      const result = loadResultFrom(event);
      if (result.status === "success" && result.workflow.kind === "draft") {
        context.activeReturn?.command.complete(result.workflow.draft);
      }
    },
    completeReturnUnsuccessfully: ({ context }) => context.activeReturn?.command.complete(null),
    completeRevalidationSuccessfully: ({ context, event }) => {
      const result = revalidateResultFrom(event);
      if (result.status === "success")
        context.activeRevalidation?.command.complete(result.workflow);
    },
    completeRecoveredRevalidation: ({ context, event }) => {
      const result = loadResultFrom(event);
      if (result.status === "success" && result.workflow.kind !== "empty") {
        context.activeRevalidation?.command.complete(result.workflow);
      }
    },
    completeRevalidationUnsuccessfully: ({ context }) =>
      context.activeRevalidation?.command.complete(null),
    completeConfirmationSuccessfully: ({ context }) =>
      context.activeConfirmation?.command.complete(true),
    completeConfirmationUnsuccessfully: ({ context }) =>
      context.activeConfirmation?.command.complete(false),
    completeReconciliationUnsuccessfully: ({ context }) => {
      context.activeUpload?.command.complete(false);
      context.activeSave?.command.complete(false);
      context.activeGeneration?.command.complete(null);
      context.activeReturn?.command.complete(null);
      context.activeRevalidation?.command.complete(null);
      context.activeConfirmation?.command.complete(false);
    },
    supersedeCommands: ({ context }) => {
      context.activeReload?.complete(false);
      context.activeUpload?.command.complete(false);
      context.activeSave?.command.complete(false);
      context.activeGeneration?.command.complete(null);
      context.activeReturn?.command.complete(null);
      context.activeRevalidation?.command.complete(null);
      context.activeConfirmation?.command.complete(false);
    },
    captureReload: assign({
      activeReload: ({ event }) => (event.type === "RELOAD" ? event.command : null),
      activeUpload: null,
      activeSave: null,
      activeGeneration: null,
      activeReturn: null,
      activeRevalidation: null,
      activeConfirmation: null,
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
    captureGeneration: assign({
      activeGeneration: ({ context, event }) =>
        event.type === "GENERATE_PREVIEW" && context.workflow?.kind === "draft"
          ? {
              draft: context.workflow.draft,
              command: event.command,
              reconciliation: null,
            }
          : null,
      error: null,
    }),
    captureReturn: assign({
      activeReturn: ({ context, event }) =>
        event.type === "RETURN_TO_DRAFT" && context.workflow?.kind === "preview"
          ? {
              preview: context.workflow.preview,
              command: event.command,
              reconciliation: null,
            }
          : null,
      error: null,
    }),
    captureRevalidation: assign({
      activeRevalidation: ({ context, event }) =>
        event.type === "REVALIDATE" && context.workflow?.kind === "preview"
          ? {
              preview: context.workflow.preview,
              command: event.command,
              reconciliation: null,
            }
          : null,
      error: null,
    }),
    captureConfirmation: assign({
      activeConfirmation: ({ event }) =>
        event.type === "CONFIRM" || event.type === "REPLAY_PENDING_CONFIRMATION"
          ? { command: event.command }
          : null,
      error: null,
    }),
    adoptPendingConfirmation: assign({
      pendingConfirmation: ({ event }) => pendingConfirmationFrom(event),
    }),
    recordConfirmationPreparationFailure: assign({
      activeConfirmation: null,
      error: "failure",
    }),
    persistConfirmationSuccess: () => undefined,
    clearPendingConfirmationStorage: () => undefined,
    clearObsoleteStoredConfirmation: () => undefined,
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
    adoptGeneratedPreview: assign({
      workflow: ({ event }) => {
        const result = generateResultFrom(event);
        return result.status === "success" ? { kind: "preview", preview: result.preview } : null;
      },
      error: null,
      activeGeneration: null,
    }),
    adoptInvalidDraft: assign({
      workflow: ({ event }) => {
        const result = generateResultFrom(event);
        return result.status === "draft-invalid" ? { kind: "draft", draft: result.draft } : null;
      },
      error: "draft-invalid",
      activeGeneration: null,
    }),
    prepareGenerationReconciliation: assign({
      activeGeneration: ({ context, event }) => {
        const result = generateResultFrom(event);
        if (
          context.activeGeneration === null ||
          (result.status !== "changed" && result.status !== "indeterminate")
        ) {
          return null;
        }
        return { ...context.activeGeneration, reconciliation: result.status };
      },
    }),
    recordGenerationFailure: assign({
      error: "failure",
      activeGeneration: null,
    }),
    adoptReturnedDraft: assign({
      workflow: ({ event }) => {
        const result = returnResultFrom(event);
        return result.status === "success" ? { kind: "draft", draft: result.draft } : null;
      },
      error: null,
      activeReturn: null,
    }),
    prepareReturnReconciliation: assign({
      activeReturn: ({ context, event }) => {
        const result = returnResultFrom(event);
        if (
          context.activeReturn === null ||
          (result.status !== "changed" && result.status !== "indeterminate")
        ) {
          return null;
        }
        return { ...context.activeReturn, reconciliation: result.status };
      },
    }),
    recordReturnFailure: assign({
      error: "failure",
      activeReturn: null,
    }),
    adoptRevalidatedWorkflow: assign({
      workflow: ({ event }) => {
        const result = revalidateResultFrom(event);
        return result.status === "success" ? result.workflow : null;
      },
      error: null,
      activeRevalidation: null,
    }),
    prepareRevalidationReconciliation: assign({
      activeRevalidation: ({ context, event }) => {
        const result = revalidateResultFrom(event);
        if (
          context.activeRevalidation === null ||
          (result.status !== "changed" && result.status !== "indeterminate")
        ) {
          return null;
        }
        return { ...context.activeRevalidation, reconciliation: result.status };
      },
    }),
    recordRevalidationFailure: assign({
      error: "failure",
      activeRevalidation: null,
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
    retainIndeterminateConfirmation: assign({
      activeConfirmation: null,
      error: "failure",
    }),
    clearFailedConfirmation: assign({
      pendingConfirmation: null,
      activeConfirmation: null,
      error: "failure",
    }),
    clearConfirmationForRediscovery: assign({
      pendingConfirmation: null,
      activeConfirmation: null,
      error: null,
    }),
    dropObsoleteConfirmationResult: assign({
      confirmationResult: ({ context }) =>
        confirmationIsSuperseded(context.workflow, context.confirmationResult)
          ? null
          : context.confirmationResult,
    }),
    adoptProvenReconciliation: assign({
      workflow: ({ event }) => {
        const result = loadResultFrom(event);
        return result.status === "success" ? result.workflow : null;
      },
      error: null,
      activeUpload: null,
      activeSave: null,
      activeGeneration: null,
      activeReturn: null,
      activeRevalidation: null,
      activeConfirmation: null,
    }),
    adoptUncreditedReconciliation: assign({
      workflow: ({ event }) => {
        const result = loadResultFrom(event);
        return result.status === "success" ? result.workflow : null;
      },
      error: "failure",
      activeUpload: null,
      activeSave: null,
      activeGeneration: null,
      activeReturn: null,
      activeRevalidation: null,
      activeConfirmation: null,
    }),
    adoptDraftChangedReconciliation: assign({
      workflow: ({ event }) => {
        const result = loadResultFrom(event);
        return result.status === "success" ? result.workflow : null;
      },
      error: "draft-changed",
      activeUpload: null,
      activeSave: null,
      activeGeneration: null,
      activeReturn: null,
      activeRevalidation: null,
      activeConfirmation: null,
    }),
    recordReconciliationFailure: assign({
      error: "failure",
      activeUpload: null,
      activeSave: null,
      activeGeneration: null,
      activeReturn: null,
      activeRevalidation: null,
      activeConfirmation: null,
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
            actions: [
              "completeReloadSuccessfully",
              "adoptLoadedWorkflow",
              "clearObsoleteStoredConfirmation",
              "dropObsoleteConfirmationResult",
            ],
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
        GENERATE_PREVIEW: {
          guard: "canGeneratePreview",
          target: "generatingPreview",
          actions: "captureGeneration",
        },
        RETURN_TO_DRAFT: {
          guard: "canRevisePreview",
          target: "returningToDraft",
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
    uploading: {
      invoke: {
        id: "uploadDraft",
        src: "uploadDraft",
        input: ({ context }) => uploadInputFrom(context),
        onDone: [
          {
            guard: "uploadSucceeded",
            target: "idle",
            actions: [
              "completeUploadSuccessfully",
              "adoptUploadedDraft",
              "clearObsoleteStoredConfirmation",
              "dropObsoleteConfirmationResult",
            ],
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
            actions: [
              "completeSaveSuccessfully",
              "adoptSavedDraft",
              "clearObsoleteStoredConfirmation",
              "dropObsoleteConfirmationResult",
            ],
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
    generatingPreview: {
      invoke: {
        id: "generatePreview",
        src: "generatePreview",
        input: ({ context }) => generationInputFrom(context),
        onDone: [
          {
            guard: "generationSucceeded",
            target: "idle",
            actions: [
              "completeGenerationSuccessfully",
              "adoptGeneratedPreview",
              "clearObsoleteStoredConfirmation",
              "dropObsoleteConfirmationResult",
            ],
          },
          {
            guard: "generationDraftInvalid",
            target: "idle",
            actions: [
              "completeGenerationUnsuccessfully",
              "adoptInvalidDraft",
              "clearObsoleteStoredConfirmation",
              "dropObsoleteConfirmationResult",
            ],
          },
          {
            guard: "generationNeedsReconciliation",
            target: "reconciling",
            actions: "prepareGenerationReconciliation",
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
    returningToDraft: {
      invoke: {
        id: "returnToDraft",
        src: "returnToDraft",
        input: ({ context }) => returnInputFrom(context),
        onDone: [
          {
            guard: "returnSucceeded",
            target: "idle",
            actions: [
              "completeReturnSuccessfully",
              "adoptReturnedDraft",
              "clearObsoleteStoredConfirmation",
              "dropObsoleteConfirmationResult",
            ],
          },
          {
            guard: "returnNeedsReconciliation",
            target: "reconciling",
            actions: "prepareReturnReconciliation",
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
        input: ({ context }) => revalidationInputFrom(context),
        onDone: [
          {
            guard: "revalidationSucceeded",
            target: "idle",
            actions: [
              "completeRevalidationSuccessfully",
              "adoptRevalidatedWorkflow",
              "clearObsoleteStoredConfirmation",
              "dropObsoleteConfirmationResult",
            ],
          },
          {
            guard: "revalidationNeedsReconciliation",
            target: "reconciling",
            actions: "prepareRevalidationReconciliation",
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
    preparingConfirmation: {
      invoke: {
        id: "prepareConfirmation",
        src: "prepareConfirmation",
        input: ({ context }) => confirmationPreparationInputFrom(context),
        onDone: {
          target: "confirming",
          actions: "adoptPendingConfirmation",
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
        input: ({ context }) => confirmationInputFrom(context),
        onDone: [
          {
            guard: "confirmationSucceeded",
            target: "refreshingAfterConfirmation",
            actions: [
              "persistConfirmationSuccess",
              "completeConfirmationSuccessfully",
              "adoptConfirmationSuccess",
            ],
          },
          {
            guard: "confirmationIndeterminate",
            target: "idle",
            actions: ["completeConfirmationUnsuccessfully", "retainIndeterminateConfirmation"],
          },
          {
            guard: "confirmationNeedsRediscovery",
            target: "refreshingAfterConfirmation",
            actions: [
              "clearPendingConfirmationStorage",
              "completeConfirmationUnsuccessfully",
              "clearConfirmationForRediscovery",
            ],
          },
          {
            target: "idle",
            actions: [
              "clearPendingConfirmationStorage",
              "completeConfirmationUnsuccessfully",
              "clearFailedConfirmation",
            ],
          },
        ],
        onError: {
          target: "idle",
          actions: ["completeConfirmationUnsuccessfully", "retainIndeterminateConfirmation"],
        },
      },
    },
    refreshingAfterConfirmation: {
      invoke: {
        id: "refreshAfterConfirmation",
        src: "loadWorkflow",
        onDone: [
          {
            guard: "loadSucceeded",
            target: "idle",
            actions: [
              "adoptLoadedWorkflow",
              "clearObsoleteStoredConfirmation",
              "dropObsoleteConfirmationResult",
            ],
          },
          { target: "error", actions: "recordLoadFailure" },
        ],
        onError: { target: "error", actions: "recordLoadFailure" },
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
            actions: [
              "completeUploadSuccessfully",
              "adoptProvenReconciliation",
              "clearObsoleteStoredConfirmation",
              "dropObsoleteConfirmationResult",
            ],
          },
          {
            guard: "saveReconciliationProven",
            target: "idle",
            actions: [
              "completeSaveSuccessfully",
              "adoptProvenReconciliation",
              "clearObsoleteStoredConfirmation",
              "dropObsoleteConfirmationResult",
            ],
          },
          {
            guard: "generationReconciliationProven",
            target: "idle",
            actions: [
              "completeRecoveredGeneration",
              "adoptProvenReconciliation",
              "clearObsoleteStoredConfirmation",
              "dropObsoleteConfirmationResult",
            ],
          },
          {
            guard: "generationFoundUnchangedOrigin",
            target: "idle",
            actions: [
              "completeGenerationUnsuccessfully",
              "adoptDraftChangedReconciliation",
              "clearObsoleteStoredConfirmation",
              "dropObsoleteConfirmationResult",
            ],
          },
          {
            guard: "returnReconciliationProven",
            target: "idle",
            actions: [
              "completeRecoveredReturn",
              "adoptProvenReconciliation",
              "clearObsoleteStoredConfirmation",
              "dropObsoleteConfirmationResult",
            ],
          },
          {
            guard: "revalidationReconciliationProven",
            target: "idle",
            actions: [
              "completeRecoveredRevalidation",
              "adoptProvenReconciliation",
              "clearObsoleteStoredConfirmation",
              "dropObsoleteConfirmationResult",
            ],
          },
          {
            guard: "loadSucceeded",
            target: "idle",
            actions: [
              "completeReconciliationUnsuccessfully",
              "adoptUncreditedReconciliation",
              "clearObsoleteStoredConfirmation",
              "dropObsoleteConfirmationResult",
            ],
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
      generatePreview: fromPromise(({ input }) => services.generatePreview(input.draft)),
      returnToDraft: fromPromise(({ input }) => services.returnToDraft(input.preview)),
      revalidatePreview: fromPromise(({ input }) => services.revalidate(input.preview)),
      confirmPreview: fromPromise(({ input }) => services.confirm(input)),
      prepareConfirmation: fromPromise(({ input }) => {
        const pending = {
          previewId: input.previewId,
          etag: input.etag,
          idempotencyKey: services.createIdempotencyKey(),
        };
        services.savePendingConfirmation(pending);
        return Promise.resolve(pending);
      }),
    },
    actions: {
      persistConfirmationSuccess: ({ event }) => {
        const result = confirmationResultFrom(event);
        if (result.status === "success") {
          try {
            services.saveConfirmationResult(result.result);
          } catch {
            // The server result remains authoritative and is retained in machine context.
          }
        }
        try {
          services.clearPendingConfirmation();
        } catch {
          // A stale recovery tuple is harmless after an in-memory success result is recorded.
        }
      },
      clearPendingConfirmationStorage: () => {
        try {
          services.clearPendingConfirmation();
        } catch {
          // Storage cleanup must not terminate an otherwise recoverable workflow.
        }
      },
      clearObsoleteStoredConfirmation: ({ context }) => {
        try {
          const stored = services.loadConfirmationResult();
          if (confirmationIsSuperseded(context.workflow, stored)) {
            services.clearConfirmationResult();
          }
        } catch {
          // Storage recovery is best-effort and cannot invalidate adopted server truth.
        }
      },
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
    if (snapshot.context.activeSave !== null) return "saving";
    if (snapshot.context.activeGeneration !== null || snapshot.context.activeReturn !== null) {
      return "generating";
    }
    return snapshot.context.activeRevalidation === null ? "uploading" : "revalidating";
  }
  if (snapshot.matches("savingResolutions")) return "saving";
  if (snapshot.matches("generatingPreview") || snapshot.matches("returningToDraft")) {
    return "generating";
  }
  if (snapshot.matches("revalidatingPreview")) return "revalidating";
  if (
    snapshot.matches("preparingConfirmation") ||
    snapshot.matches("confirming") ||
    snapshot.matches("refreshingAfterConfirmation")
  ) {
    return "confirming";
  }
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
