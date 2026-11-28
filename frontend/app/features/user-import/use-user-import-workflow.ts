import { useActorRef, useSelector } from "@xstate/react";
import { useCallback, useEffect, useMemo, useRef } from "react";

import type { ApiRequest } from "../../auth/session";
import { useSession } from "../../auth/session-context";
import {
  confirmImportPreview,
  createImportDraft,
  generateImportPreview,
  loadImportWorkflow,
  revalidateImportPreview,
  returnPreviewToDraft,
  updateImportDraftSettings,
  type ImportInheritance,
} from "./api";
import type {
  FirstRow,
  UserImportConfirmationResult,
  UserImportDraftSettings,
  UserImportIssue,
  UserImportPreview,
  UserImportWorkflow,
} from "./model";
import {
  clearPendingImportConfirmation,
  loadPendingImportConfirmation,
  savePendingImportConfirmation,
  type PendingImportConfirmation,
} from "./pending-confirmation";
import {
  provideUserImportMachine,
  selectConfirmationResult,
  selectError,
  selectMutation,
  selectReconciliationKey,
  selectUploadIssues,
  selectWorkflowState,
  type UserImportCommand,
  type UserImportMachineEvent,
  type UserImportMachineServices,
  type UserImportMutationStatus,
  type UserImportWorkflowError,
  type UserImportWorkflowState,
} from "./user-import-machine";

export type {
  UserImportMutationStatus,
  UserImportWorkflowError,
  UserImportWorkflowState,
} from "./user-import-machine";

export type UseUserImportWorkflowResult = {
  state: UserImportWorkflowState;
  mutation: UserImportMutationStatus;
  error: UserImportWorkflowError;
  uploadIssues: UserImportIssue[];
  reconciliationKey: number;
  confirmationResult: UserImportConfirmationResult | null;
  upload: (file: File, firstRow: FirstRow, inheritFrom?: ImportInheritance) => Promise<boolean>;
  saveSettings: (settings: UserImportDraftSettings) => Promise<boolean>;
  flushSettings: () => Promise<boolean>;
  generatePreview: () => Promise<UserImportPreview | null>;
  returnToMap: () => Promise<boolean>;
  revalidate: () => Promise<UserImportPreview | null>;
  confirm: () => Promise<boolean>;
  replayPendingConfirmation: () => Promise<boolean>;
  reload: () => Promise<boolean>;
};

function createServices(request: ApiRequest): UserImportMachineServices {
  return {
    load: () => loadImportWorkflow(request),
    upload: (file, firstRow, inheritFrom) =>
      createImportDraft(request, file, firstRow, inheritFrom),
    saveSettings: (draft, settings) =>
      updateImportDraftSettings(request, draft.id, draft.etag, settings),
    generatePreview: (draft) => generateImportPreview(request, draft.id, draft.etag),
    returnToMap: (preview) => returnPreviewToDraft(request, preview.id, preview.etag),
    revalidate: (preview) => revalidateImportPreview(request, preview.id, preview.etag),
    confirm: (pending) =>
      confirmImportPreview(request, pending.previewId, pending.etag, pending.idempotencyKey),
    savePendingConfirmation: savePendingImportConfirmation,
    clearPendingConfirmation: clearPendingImportConfirmation,
    createIdempotencyKey: () => crypto.randomUUID(),
  };
}

function safeLoadPendingConfirmation(): PendingImportConfirmation | null {
  try {
    return loadPendingImportConfirmation();
  } catch {
    return null;
  }
}

type PendingCommand = { settleFallback: () => void };

export function useUserImportWorkflow(): UseUserImportWorkflowResult {
  const { request } = useSession();
  const services = useMemo(() => createServices(request), [request]);
  const machine = useMemo(() => provideUserImportMachine(services), [services]);
  const input = useMemo(() => ({ pendingConfirmation: safeLoadPendingConfirmation() }), []);
  const actor = useActorRef(machine, { input });
  const state = useSelector(actor, selectWorkflowState);
  const mutation = useSelector(actor, selectMutation);
  const error = useSelector(actor, selectError);
  const uploadIssues = useSelector(actor, selectUploadIssues);
  const reconciliationKey = useSelector(actor, selectReconciliationKey);
  const confirmationResult = useSelector(actor, selectConfirmationResult);
  const nextCommandId = useRef(0);
  const pendingCommands = useRef(new Map<number, PendingCommand>());

  const sendCommand = useCallback(
    <T>(
      createEvent: (command: UserImportCommand<T>) => UserImportMachineEvent,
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
    (file: File, firstRow: FirstRow, inheritFrom?: ImportInheritance) =>
      sendCommand((command) => ({ type: "UPLOAD", file, firstRow, inheritFrom, command }), false),
    [sendCommand],
  );
  const saveSettings = useCallback(
    (settings: UserImportDraftSettings) =>
      sendCommand((command) => ({ type: "SAVE_SETTINGS", settings, command }), false),
    [sendCommand],
  );
  const flushSettings = useCallback(
    () => sendCommand((command) => ({ type: "FLUSH_SETTINGS", command }), false),
    [sendCommand],
  );
  const generatePreviewAction = useCallback(
    () =>
      sendCommand<UserImportPreview | null>(
        (command) => ({ type: "GENERATE_PREVIEW", command }),
        null,
      ),
    [sendCommand],
  );
  const returnToMap = useCallback(
    () => sendCommand((command) => ({ type: "RETURN_TO_MAP", command }), false),
    [sendCommand],
  );
  const revalidate = useCallback(
    () =>
      sendCommand<UserImportPreview | null>((command) => ({ type: "REVALIDATE", command }), null),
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
    reconciliationKey,
    confirmationResult,
    upload,
    saveSettings,
    flushSettings,
    generatePreview: generatePreviewAction,
    returnToMap,
    revalidate,
    confirm,
    replayPendingConfirmation,
    reload,
  };
}

export function workflowFromState(state: UserImportWorkflowState): UserImportWorkflow | null {
  switch (state.status) {
    case "empty":
      return { kind: "empty" };
    case "draft":
      return { kind: "draft", draft: state.draft };
    case "preview":
      return { kind: "preview", preview: state.preview };
    case "error":
      return state.workflow;
    default:
      return null;
  }
}
