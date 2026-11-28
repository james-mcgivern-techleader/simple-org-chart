import { useActorRef, useSelector } from "@xstate/react";
import { useCallback, useEffect, useMemo, useRef } from "react";

import type { ApiRequest } from "../../auth/session";
import { useSession } from "../../auth/session-context";
import {
  confirmOrganisationImportPreview,
  createOrganisationImportDraft,
  generateOrganisationImportPreview,
  loadOrganisationImportWorkflow,
  revalidateOrganisationImportPreview,
  returnOrganisationPreviewToDraft,
  updateOrganisationImportResolutions,
} from "./api";
import {
  clearOrganisationImportConfirmationResult,
  loadOrganisationImportConfirmationResult,
  saveOrganisationImportConfirmationResult,
} from "./confirmation-result";
import type {
  OrganisationExistingEmailStrategy,
  OrganisationImportConfirmationResult,
  OrganisationImportDraft,
  OrganisationImportIssue,
  OrganisationImportPreview,
  OrganisationImportWorkflow,
  TeamColourDecision,
} from "./model";
import {
  provideOrganisationImportMachine,
  selectConfirmationResult,
  selectError,
  selectMutation,
  selectUploadIssues,
  selectWorkflowState,
  type OrganisationImportCommand,
  type OrganisationImportMachineEvent,
  type OrganisationImportMachineServices,
  type OrganisationImportMutationStatus,
  type OrganisationImportWorkflowError,
  type OrganisationImportWorkflowState,
} from "./organisation-import-machine";
import {
  clearPendingOrganisationImportConfirmation,
  loadPendingOrganisationImportConfirmation,
  savePendingOrganisationImportConfirmation,
} from "./pending-confirmation";

export type {
  OrganisationImportMutationStatus,
  OrganisationImportWorkflowError,
  OrganisationImportWorkflowState,
} from "./organisation-import-machine";

export type UseOrganisationImportWorkflowResult = {
  state: OrganisationImportWorkflowState;
  mutation: OrganisationImportMutationStatus;
  error: OrganisationImportWorkflowError;
  uploadIssues: OrganisationImportIssue[];
  confirmationResult: OrganisationImportConfirmationResult | null;
  reload: () => Promise<boolean>;
  upload: (file: File, strategy: OrganisationExistingEmailStrategy) => Promise<boolean>;
  saveResolutions: (
    strategy: OrganisationExistingEmailStrategy,
    decisions: TeamColourDecision[],
  ) => Promise<boolean>;
  generatePreview: () => Promise<OrganisationImportPreview | null>;
  returnToDraft: () => Promise<OrganisationImportDraft | null>;
  revalidate: () => Promise<Exclude<OrganisationImportWorkflow, { kind: "empty" }> | null>;
  confirm: () => Promise<boolean>;
  replayPendingConfirmation: () => Promise<boolean>;
};

function createServices(request: ApiRequest): OrganisationImportMachineServices {
  return {
    load: () => loadOrganisationImportWorkflow(request),
    upload: (file, strategy) => createOrganisationImportDraft(request, file, strategy),
    saveResolutions: (draft, strategy, decisions) =>
      updateOrganisationImportResolutions(request, draft.id, draft.etag, strategy, decisions),
    generatePreview: (draft) => generateOrganisationImportPreview(request, draft.id, draft.etag),
    returnToDraft: (preview) => returnOrganisationPreviewToDraft(request, preview.id, preview.etag),
    revalidate: (preview) => revalidateOrganisationImportPreview(request, preview.id, preview.etag),
    confirm: (pending) =>
      confirmOrganisationImportPreview(
        request,
        pending.previewId,
        pending.etag,
        pending.idempotencyKey,
      ),
    loadPendingConfirmation: loadPendingOrganisationImportConfirmation,
    savePendingConfirmation: savePendingOrganisationImportConfirmation,
    clearPendingConfirmation: clearPendingOrganisationImportConfirmation,
    loadConfirmationResult: loadOrganisationImportConfirmationResult,
    saveConfirmationResult: saveOrganisationImportConfirmationResult,
    clearConfirmationResult: clearOrganisationImportConfirmationResult,
    createIdempotencyKey: () => crypto.randomUUID(),
  };
}

type PendingCommand = { settleFallback: () => void };

export function useOrganisationImportWorkflow(): UseOrganisationImportWorkflowResult {
  const { request } = useSession();
  const services = useMemo(() => createServices(request), [request]);
  const machine = useMemo(() => provideOrganisationImportMachine(services), [services]);
  const input = useMemo(
    () => ({ pendingConfirmation: services.loadPendingConfirmation() }),
    [services],
  );
  const actor = useActorRef(machine, { input });
  const state = useSelector(actor, selectWorkflowState);
  const mutation = useSelector(actor, selectMutation);
  const error = useSelector(actor, selectError);
  const uploadIssues = useSelector(actor, selectUploadIssues);
  const confirmationResult = useSelector(actor, selectConfirmationResult);
  const nextCommandId = useRef(0);
  const pendingCommands = useRef(new Map<number, PendingCommand>());

  const sendCommand = useCallback(
    <T>(
      createEvent: (command: OrganisationImportCommand<T>) => OrganisationImportMachineEvent,
      fallback: T,
    ): Promise<T> =>
      new Promise<T>((resolve) => {
        const id = ++nextCommandId.current;
        const complete = (value: T) => {
          if (!pendingCommands.current.delete(id)) return;
          resolve(value);
        };
        pendingCommands.current.set(id, { settleFallback: () => complete(fallback) });
        actor.send(createEvent({ id, complete }));
      }),
    [actor],
  );

  useEffect(
    () => () => {
      for (const pending of [...pendingCommands.current.values()]) pending.settleFallback();
    },
    [],
  );

  const reload = useCallback(
    () => sendCommand((command) => ({ type: "RELOAD", command }), false),
    [sendCommand],
  );
  const upload = useCallback(
    (file: File, strategy: OrganisationExistingEmailStrategy) =>
      sendCommand((command) => ({ type: "UPLOAD", file, strategy, command }), false),
    [sendCommand],
  );
  const saveResolutions = useCallback(
    (strategy: OrganisationExistingEmailStrategy, decisions: TeamColourDecision[]) =>
      sendCommand((command) => ({ type: "SAVE_RESOLUTIONS", strategy, decisions, command }), false),
    [sendCommand],
  );
  const generatePreview = useCallback(
    () =>
      sendCommand<OrganisationImportPreview | null>(
        (command) => ({ type: "GENERATE_PREVIEW", command }),
        null,
      ),
    [sendCommand],
  );
  const returnToDraft = useCallback(
    () =>
      sendCommand<OrganisationImportDraft | null>(
        (command) => ({ type: "RETURN_TO_DRAFT", command }),
        null,
      ),
    [sendCommand],
  );
  const revalidate = useCallback(
    () =>
      sendCommand<Exclude<OrganisationImportWorkflow, { kind: "empty" }> | null>(
        (command) => ({ type: "REVALIDATE", command }),
        null,
      ),
    [sendCommand],
  );
  const confirm = useCallback(
    () => sendCommand((command) => ({ type: "CONFIRM", command }), false),
    [sendCommand],
  );
  const replayPendingConfirmation = useCallback(
    () => sendCommand((command) => ({ type: "REPLAY_PENDING_CONFIRMATION", command }), false),
    [sendCommand],
  );

  return {
    state,
    mutation,
    error,
    uploadIssues,
    confirmationResult,
    reload,
    upload,
    saveResolutions,
    generatePreview,
    returnToDraft,
    revalidate,
    confirm,
    replayPendingConfirmation,
  };
}
