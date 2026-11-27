import { useCallback, useEffect, useRef, useState } from "react";

import { useSession } from "../../auth/session-context";
import {
  createImportDraft,
  confirmImportPreview,
  generateImportPreview,
  loadImportWorkflow,
  revalidateImportPreview,
  returnPreviewToDraft,
  updateImportDraftSettings,
  type ImportInheritance,
  type ImportMutationFailure,
} from "./api";
import type {
  FirstRow,
  UserImportDraft,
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

export type UserImportWorkflowState =
  | { status: "loading" }
  | { status: "empty" }
  | { status: "draft"; draft: UserImportDraft }
  | { status: "preview"; preview: UserImportPreview }
  | { status: "error"; workflow: UserImportWorkflow | null };

export type UserImportMutationStatus = "idle" | "saving" | "generating" | "uploading" | "revalidating" | "confirming";
export type UserImportWorkflowError = "failure" | "mapping-rejected" | "upload-rejected" | null;

type SaveWaiter = (saved: boolean) => void;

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

function stateFromWorkflow(workflow: UserImportWorkflow): UserImportWorkflowState {
  switch (workflow.kind) {
    case "empty": return { status: "empty" };
    case "draft": return { status: "draft", draft: workflow.draft };
    case "preview": return { status: "preview", preview: workflow.preview };
  }
}

function workflowFromState(state: UserImportWorkflowState): UserImportWorkflow | null {
  switch (state.status) {
    case "empty": return { kind: "empty" };
    case "draft": return { kind: "draft", draft: state.draft };
    case "preview": return { kind: "preview", preview: state.preview };
    case "error": return state.workflow;
    default: return null;
  }
}

export function useUserImportWorkflow(): UseUserImportWorkflowResult {
  const { request } = useSession();
  const [state, setState] = useState<UserImportWorkflowState>({ status: "loading" });
  const [mutation, setMutation] = useState<UserImportMutationStatus>("idle");
  const [error, setError] = useState<UserImportWorkflowError>(null);
  const [uploadIssues, setUploadIssues] = useState<UserImportIssue[]>([]);
  const [reconciliationKey, setReconciliationKey] = useState(0);
  const [confirmationResult, setConfirmationResult] = useState<UserImportConfirmationResult | null>(null);
  const mounted = useRef(false);
  const generation = useRef(0);
  const workflow = useRef<UserImportWorkflow | null>(null);
  const latestSettings = useRef<UserImportDraftSettings | null>(null);
  const saveWaiters = useRef<SaveWaiter[]>([]);
  const saveRunning = useRef(false);
  const transitionRunning = useRef(false);

  const applyWorkflow = useCallback((next: UserImportWorkflow) => {
    workflow.current = next;
    setState(stateFromWorkflow(next));
    setError(null);
  }, []);

  const settleSaves = useCallback((saved: boolean) => {
    const waiters = saveWaiters.current.splice(0);
    for (const waiter of waiters) waiter(saved);
  }, []);

  const rediscover = useCallback(async (operationGeneration: number): Promise<boolean> => {
    const result = await loadImportWorkflow(request);
    if (!mounted.current || generation.current !== operationGeneration) return false;
    if (result.status === "success") {
      applyWorkflow(result.workflow);
      setReconciliationKey((current) => current + 1);
      return true;
    }
    setState({ status: "error", workflow: workflow.current });
    setError("failure");
    return false;
  }, [applyWorkflow, request]);

  const reload = useCallback(async (): Promise<boolean> => {
    const operationGeneration = ++generation.current;
    if (mounted.current) {
      setState({ status: "loading" });
      setError(null);
    }
    return rediscover(operationGeneration);
  }, [rediscover]);

  useEffect(() => {
    mounted.current = true;
    const operationGeneration = ++generation.current;
    void rediscover(operationGeneration);
    return () => {
      mounted.current = false;
      settleSaves(false);
    };
  }, [rediscover, settleSaves]);

  const reconcileMutation = useCallback(async (
    result: ImportMutationFailure,
    operationGeneration: number,
  ): Promise<boolean> => {
    if (result.status === "changed" || result.status === "indeterminate") {
      return rediscover(operationGeneration);
    }
    if (mounted.current && generation.current === operationGeneration) setError("failure");
    return false;
  }, [rediscover]);

  const upload = useCallback(async (
    file: File,
    firstRow: FirstRow,
    inheritFrom?: ImportInheritance,
  ): Promise<boolean> => {
    if (state.status === "error" || transitionRunning.current || loadPendingImportConfirmation() !== null) return false;
    if (saveRunning.current || latestSettings.current !== null) {
      const saved = await new Promise<boolean>((resolve) => saveWaiters.current.push(resolve));
      if (!saved || transitionRunning.current) return false;
    }
    transitionRunning.current = true;
    const origin = workflow.current;
    const operationGeneration = ++generation.current;
    setMutation("uploading");
    setError(null);
    setUploadIssues([]);
    try {
      const result = await createImportDraft(request, file, firstRow, inheritFrom);
      if (!mounted.current || generation.current !== operationGeneration) return false;
      let succeeded = false;
      if (result.status === "success") {
        setConfirmationResult(null);
        applyWorkflow({ kind: "draft", draft: result.draft });
        succeeded = true;
      } else if (result.status === "upload-rejected") {
        setUploadIssues(result.issues);
        setError("upload-rejected");
      } else {
        succeeded = await reconcileMutation(result, operationGeneration);
        if (succeeded) {
          const recovered = workflow.current;
          const originIdentity = origin?.kind === "draft" ? `draft:${origin.draft.id}`
            : origin?.kind === "preview" ? `preview:${origin.preview.id}` : "empty";
          const recoveredIdentity = recovered?.kind === "draft" ? `draft:${recovered.draft.id}`
            : recovered?.kind === "preview" ? `preview:${recovered.preview.id}` : "empty";
          succeeded = originIdentity !== recoveredIdentity;
          if (!succeeded) setError("failure");
        }
      }
      return succeeded;
    } finally {
      transitionRunning.current = false;
      if (mounted.current && generation.current === operationGeneration) setMutation("idle");
    }
  }, [applyWorkflow, reconcileMutation, request, state.status]);

  const drainSaves = useCallback(async () => {
    if (saveRunning.current) return;
    saveRunning.current = true;
    const saveGeneration = generation.current;
    let saved = true;
    while (latestSettings.current !== null) {
      const nextSettings = latestSettings.current;
      latestSettings.current = null;
      const current = workflow.current;
      if (current?.kind !== "draft") {
        saved = false;
        break;
      }
      const operationGeneration = generation.current;
      const originDraftId = current.draft.id;
      setMutation("saving");
      const result = await updateImportDraftSettings(request, current.draft.id, current.draft.etag, nextSettings);
      if (!mounted.current || generation.current !== operationGeneration
        || workflow.current?.kind !== "draft" || workflow.current.draft.id !== originDraftId) {
        saved = false;
        break;
      }
      if (result.status === "success") {
        applyWorkflow({ kind: "draft", draft: result.draft });
        continue;
      }
      saved = false;
      latestSettings.current = null;
      await reconcileMutation(result, operationGeneration);
      break;
    }
    saveRunning.current = false;
    if (mounted.current && generation.current === saveGeneration) {
      setMutation("idle");
    }
    settleSaves(saved);
  }, [applyWorkflow, reconcileMutation, request, settleSaves]);

  const saveSettings = useCallback((settings: UserImportDraftSettings): Promise<boolean> => {
    if (state.status === "error" || transitionRunning.current || loadPendingImportConfirmation() !== null
      || workflow.current?.kind !== "draft") {
      return Promise.resolve(false);
    }
    latestSettings.current = settings;
    const result = new Promise<boolean>((resolve) => saveWaiters.current.push(resolve));
    void drainSaves();
    return result;
  }, [drainSaves, state.status]);

  const flushSettings = useCallback((): Promise<boolean> => {
    if (!saveRunning.current && latestSettings.current === null) return Promise.resolve(true);
    return new Promise<boolean>((resolve) => saveWaiters.current.push(resolve));
  }, []);

  const generatePreviewAction = useCallback(async (): Promise<UserImportPreview | null> => {
    if (state.status === "error" || transitionRunning.current || loadPendingImportConfirmation() !== null
      || !(await flushSettings())) return null;
    const current = workflow.current;
    if (current?.kind !== "draft") return null;
    transitionRunning.current = true;
    const operationGeneration = ++generation.current;
    setMutation("generating");
    setError(null);
    try {
      const result = await generateImportPreview(request, current.draft.id, current.draft.etag);
      if (!mounted.current || generation.current !== operationGeneration) return null;
      let generated: UserImportPreview | null = null;
      if (result.status === "success") {
        generated = result.preview;
        applyWorkflow({ kind: "preview", preview: result.preview });
      } else if (result.status === "mapping-rejected") {
        applyWorkflow({ kind: "draft", draft: result.draft });
        setError("mapping-rejected");
      } else {
        await reconcileMutation(result, operationGeneration);
        if (workflow.current?.kind === "preview") generated = workflow.current.preview;
      }
      return generated;
    } finally {
      transitionRunning.current = false;
      if (mounted.current && generation.current === operationGeneration) setMutation("idle");
    }
  }, [applyWorkflow, flushSettings, reconcileMutation, request, state.status]);

  const returnToMap = useCallback(async (): Promise<boolean> => {
    if (state.status === "error" || transitionRunning.current || loadPendingImportConfirmation() !== null) return false;
    const current = workflow.current;
    if (current?.kind !== "preview") return false;
    transitionRunning.current = true;
    const operationGeneration = ++generation.current;
    setMutation("generating");
    setError(null);
    try {
      const result = await returnPreviewToDraft(request, current.preview.id, current.preview.etag);
      if (!mounted.current || generation.current !== operationGeneration) return false;
      return result.status === "success"
        ? (applyWorkflow({ kind: "draft", draft: result.draft }), true)
        : await reconcileMutation(result, operationGeneration);
    } finally {
      transitionRunning.current = false;
      if (mounted.current && generation.current === operationGeneration) setMutation("idle");
    }
  }, [applyWorkflow, reconcileMutation, request, state.status]);

  const revalidate = useCallback(async (): Promise<UserImportPreview | null> => {
    if (state.status === "error" || transitionRunning.current || loadPendingImportConfirmation() !== null) return null;
    const current = workflow.current;
    if (current?.kind !== "preview") return null;
    const originPreviewId = current.preview.id;
    transitionRunning.current = true;
    const operationGeneration = ++generation.current;
    setMutation("revalidating");
    setError(null);
    try {
      const result = await revalidateImportPreview(request, current.preview.id, current.preview.etag);
      if (!mounted.current || generation.current !== operationGeneration) return null;
      let revalidated: UserImportPreview | null = null;
      if (result.status === "success") {
        revalidated = result.preview;
        applyWorkflow({ kind: "preview", preview: result.preview });
      } else {
        await reconcileMutation(result, operationGeneration);
        if (workflow.current?.kind === "preview" && workflow.current.preview.id !== originPreviewId) {
          revalidated = workflow.current.preview;
        } else if (mounted.current && generation.current === operationGeneration) {
          setError("failure");
        }
      }
      return revalidated;
    } finally {
      transitionRunning.current = false;
      if (mounted.current && generation.current === operationGeneration) setMutation("idle");
    }
  }, [applyWorkflow, reconcileMutation, request, state.status]);

  const runConfirmation = useCallback(async (pending: PendingImportConfirmation): Promise<boolean> => {
    if (state.status === "error" || transitionRunning.current) return false;
    transitionRunning.current = true;
    const operationGeneration = ++generation.current;
    setMutation("confirming");
    setError(null);
    try {
      const result = await confirmImportPreview(
        request, pending.previewId, pending.etag, pending.idempotencyKey,
      );
      if (!mounted.current || generation.current !== operationGeneration) return false;
      if (result.status === "success") {
        clearPendingImportConfirmation();
        setConfirmationResult(result.result);
        return true;
      }
      if (result.status !== "failure" || !result.indeterminate) {
        clearPendingImportConfirmation();
        if (result.status === "stale" || result.status === "not-confirmable") {
          await rediscover(operationGeneration);
        } else {
          setError("failure");
        }
      } else {
        setError("failure");
      }
      return false;
    } finally {
      transitionRunning.current = false;
      if (mounted.current && generation.current === operationGeneration) setMutation("idle");
    }
  }, [rediscover, request, state.status]);

  const confirm = useCallback(async (): Promise<boolean> => {
    if (state.status === "error" || transitionRunning.current) return false;
    const current = workflow.current;
    const stored = loadPendingImportConfirmation();
    if (stored) return runConfirmation(stored);
    if (current?.kind !== "preview" || !current.preview.valid || current.preview.stale
      || current.preview.confirmed || !current.preview.confirmable) return false;
    const pending = {
      previewId: current.preview.id,
      etag: current.preview.etag,
      idempotencyKey: crypto.randomUUID(),
    };
    savePendingImportConfirmation(pending);
    return runConfirmation(pending);
  }, [runConfirmation, state.status]);

  const replayPendingConfirmation = useCallback(async (): Promise<boolean> => {
    const pending = loadPendingImportConfirmation();
    return pending ? runConfirmation(pending) : false;
  }, [runConfirmation]);

  return {
    state, mutation, error, uploadIssues, reconciliationKey, confirmationResult,
    upload, saveSettings, flushSettings,
    generatePreview: generatePreviewAction,
    returnToMap, revalidate, confirm, replayPendingConfirmation, reload,
  };
}

export { workflowFromState };

