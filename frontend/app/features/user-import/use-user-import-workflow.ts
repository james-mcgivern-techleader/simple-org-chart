import { useCallback, useEffect, useRef, useState } from "react";

import { useSession } from "../../auth/session-context";
import {
  createImportDraft,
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
  UserImportDraftSettings,
  UserImportIssue,
  UserImportPreview,
  UserImportWorkflow,
} from "./model";

export type UserImportWorkflowState =
  | { status: "loading" }
  | { status: "empty" }
  | { status: "draft"; draft: UserImportDraft }
  | { status: "preview"; preview: UserImportPreview }
  | { status: "error"; workflow: UserImportWorkflow | null };

export type UserImportMutationStatus = "idle" | "saving" | "generating" | "uploading" | "revalidating";
export type UserImportWorkflowError = "failure" | "mapping-rejected" | "upload-rejected" | null;

type SaveWaiter = (saved: boolean) => void;

export type UseUserImportWorkflowResult = {
  state: UserImportWorkflowState;
  mutation: UserImportMutationStatus;
  error: UserImportWorkflowError;
  uploadIssues: UserImportIssue[];
  upload: (file: File, firstRow: FirstRow, inheritFrom?: ImportInheritance) => Promise<boolean>;
  saveSettings: (settings: UserImportDraftSettings) => Promise<boolean>;
  flushSettings: () => Promise<boolean>;
  generatePreview: () => Promise<UserImportPreview | null>;
  returnToMap: () => Promise<boolean>;
  revalidate: () => Promise<UserImportPreview | null>;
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
  const mounted = useRef(false);
  const generation = useRef(0);
  const workflow = useRef<UserImportWorkflow | null>(null);
  const latestSettings = useRef<UserImportDraftSettings | null>(null);
  const saveWaiters = useRef<SaveWaiter[]>([]);
  const saveRunning = useRef(false);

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
    if (state.status === "error") return false;
    const operationGeneration = ++generation.current;
    setMutation("uploading");
    setError(null);
    setUploadIssues([]);
    const result = await createImportDraft(request, file, firstRow, inheritFrom);
    if (!mounted.current || generation.current !== operationGeneration) return false;
    let succeeded = false;
    if (result.status === "success") {
      applyWorkflow({ kind: "draft", draft: result.draft });
      succeeded = true;
    } else if (result.status === "upload-rejected") {
      setUploadIssues(result.issues);
      setError("upload-rejected");
    } else {
      succeeded = await reconcileMutation(result, operationGeneration);
    }
    if (mounted.current && generation.current === operationGeneration) setMutation("idle");
    return succeeded;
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
      setMutation("saving");
      const result = await updateImportDraftSettings(request, current.draft.id, current.draft.etag, nextSettings);
      if (!mounted.current || generation.current !== operationGeneration) {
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
    if (state.status === "error" || workflow.current?.kind !== "draft") return Promise.resolve(false);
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
    if (state.status === "error" || !(await flushSettings())) return null;
    const current = workflow.current;
    if (current?.kind !== "draft") return null;
    const operationGeneration = ++generation.current;
    setMutation("generating");
    setError(null);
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
    if (mounted.current && generation.current === operationGeneration) setMutation("idle");
    return generated;
  }, [applyWorkflow, flushSettings, reconcileMutation, request, state.status]);

  const returnToMap = useCallback(async (): Promise<boolean> => {
    if (state.status === "error") return false;
    const current = workflow.current;
    if (current?.kind !== "preview") return false;
    const operationGeneration = ++generation.current;
    setMutation("generating");
    setError(null);
    const result = await returnPreviewToDraft(request, current.preview.id, current.preview.etag);
    if (!mounted.current || generation.current !== operationGeneration) return false;
    const succeeded = result.status === "success"
      ? (applyWorkflow({ kind: "draft", draft: result.draft }), true)
      : await reconcileMutation(result, operationGeneration);
    if (mounted.current && generation.current === operationGeneration) setMutation("idle");
    return succeeded;
  }, [applyWorkflow, reconcileMutation, request, state.status]);

  const revalidate = useCallback(async (): Promise<UserImportPreview | null> => {
    if (state.status === "error") return null;
    const current = workflow.current;
    if (current?.kind !== "preview") return null;
    const operationGeneration = ++generation.current;
    setMutation("revalidating");
    setError(null);
    const result = await revalidateImportPreview(request, current.preview.id);
    if (!mounted.current || generation.current !== operationGeneration) return null;
    let revalidated: UserImportPreview | null = null;
    if (result.status === "success") {
      revalidated = result.preview;
      applyWorkflow({ kind: "preview", preview: result.preview });
    } else {
      await reconcileMutation(result, operationGeneration);
      if (workflow.current?.kind === "preview") revalidated = workflow.current.preview;
    }
    if (mounted.current && generation.current === operationGeneration) setMutation("idle");
    return revalidated;
  }, [applyWorkflow, reconcileMutation, request, state.status]);

  return {
    state, mutation, error, uploadIssues,
    upload, saveSettings, flushSettings,
    generatePreview: generatePreviewAction,
    returnToMap, revalidate, reload,
  };
}

export { workflowFromState };

