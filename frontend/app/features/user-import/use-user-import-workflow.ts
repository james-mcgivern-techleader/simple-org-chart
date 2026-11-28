import { useCallback, useEffect, useRef, useState } from "react";

import { useSession } from "../../auth/session-context";
import { useImportWorkflowRunner } from "../import-workflow/use-import-workflow-runner";
import {
  createImportDraft,
  confirmImportPreview,
  generateImportPreview,
  loadImportWorkflow,
  revalidateImportPreview,
  returnPreviewToDraft,
  updateImportDraftSettings,
  type ImportInheritance,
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

export type UserImportMutationStatus =
  "idle" | "saving" | "generating" | "uploading" | "revalidating" | "confirming";
export type UserImportWorkflowError = "failure" | "mapping-rejected" | "upload-rejected" | null;

type SaveWaiter = (saved: boolean) => void;
type ActiveMutation = Exclude<UserImportMutationStatus, "idle">;
type WorkflowError = Exclude<UserImportWorkflowError, null>;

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

function stateFromWorkflow(
  workflow: UserImportWorkflow,
): Exclude<UserImportWorkflowState, { status: "loading" | "error" }> {
  switch (workflow.kind) {
    case "empty":
      return { status: "empty" };
    case "draft":
      return { status: "draft", draft: workflow.draft };
    case "preview":
      return { status: "preview", preview: workflow.preview };
  }
}

function workflowFromState(state: UserImportWorkflowState): UserImportWorkflow | null {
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

function identity(workflow: UserImportWorkflow | null): string {
  return workflow?.kind === "draft"
    ? `draft:${workflow.draft.id}`
    : workflow?.kind === "preview"
      ? `preview:${workflow.preview.id}`
      : "empty";
}

// eslint-disable-next-line max-lines-per-function -- legacy complexity debt
export function useUserImportWorkflow(): UseUserImportWorkflowResult {
  const { request } = useSession();
  const [uploadIssues, setUploadIssues] = useState<UserImportIssue[]>([]);
  const [reconciliationKey, setReconciliationKey] = useState(0);
  const [confirmationResult, setConfirmationResult] = useState<UserImportConfirmationResult | null>(
    null,
  );
  const latestSettings = useRef<UserImportDraftSettings | null>(null);
  const saveWaiters = useRef<SaveWaiter[]>([]);
  const saveRunning = useRef(false);

  const load = useCallback(() => loadImportWorkflow(request), [request]);
  const onAdopt = useCallback((_workflow: UserImportWorkflow, source: "apply" | "load") => {
    if (source === "load") setReconciliationKey((current) => current + 1);
  }, []);
  const runner = useImportWorkflowRunner<
    UserImportDraft,
    UserImportPreview,
    ActiveMutation,
    WorkflowError
  >({
    load,
    hasPendingConfirmation: () => loadPendingImportConfirmation() !== null,
    toState: stateFromWorkflow,
    onAdopt,
  });
  const { state, mutation, error, current, apply, setError, reload, run, reconcile } = runner;

  const settleSaves = useCallback((saved: boolean) => {
    const waiters = saveWaiters.current.splice(0);
    for (const waiter of waiters) waiter(saved);
  }, []);

  useEffect(() => () => settleSaves(false), [settleSaves]);

  const upload = useCallback(
    async (file: File, firstRow: FirstRow, inheritFrom?: ImportInheritance): Promise<boolean> => {
      if (state.status === "error") return false;
      if (saveRunning.current || latestSettings.current !== null) {
        const saved = await new Promise<boolean>((resolve) => saveWaiters.current.push(resolve));
        if (!saved) return false;
      }
      const origin = current();
      return run(
        "uploading",
        () => {
          setUploadIssues([]);
          return createImportDraft(request, file, firstRow, inheritFrom);
        },
        async (result, operation) => {
          if (result.status === "success") {
            setConfirmationResult(null);
            apply({ kind: "draft", draft: result.draft });
            return true;
          }
          if (result.status === "upload-rejected") {
            setUploadIssues(result.issues);
            setError("upload-rejected");
            return false;
          }
          const recovered = await reconcile(
            result,
            operation,
            (next) => identity(next) !== identity(origin),
          );
          if (recovered) setConfirmationResult(null);
          return recovered;
        },
      );
    },
    [apply, current, reconcile, request, run, setError, state.status],
  );

  const drainSaves = useCallback(async () => {
    if (saveRunning.current) return;
    saveRunning.current = true;
    let saved = true;
    while (latestSettings.current !== null) {
      const nextSettings = latestSettings.current;
      latestSettings.current = null;
      const active = current();
      if (active?.kind !== "draft") {
        saved = false;
        break;
      }
      const originId = active.draft.id;
      const accepted = await run(
        "saving",
        () => updateImportDraftSettings(request, active.draft.id, active.draft.etag, nextSettings),
        async (result, operation) => {
          if (result.status === "success") {
            apply({ kind: "draft", draft: result.draft });
            return true;
          }
          return reconcile(
            result,
            operation,
            (next) =>
              next.kind === "draft" &&
              next.draft.id === originId &&
              next.draft.etag !== active.draft.etag,
          );
        },
      );
      if (!accepted) {
        saved = false;
        latestSettings.current = null;
        break;
      }
    }
    saveRunning.current = false;
    settleSaves(saved);
  }, [apply, current, reconcile, request, run, settleSaves]);

  const saveSettings = useCallback(
    (settings: UserImportDraftSettings): Promise<boolean> => {
      if (
        state.status === "error" ||
        (mutation !== "idle" && !saveRunning.current) ||
        loadPendingImportConfirmation() !== null ||
        current()?.kind !== "draft"
      ) {
        return Promise.resolve(false);
      }
      latestSettings.current = settings;
      const result = new Promise<boolean>((resolve) => saveWaiters.current.push(resolve));
      void drainSaves();
      return result;
    },
    [current, drainSaves, mutation, state.status],
  );

  const flushSettings = useCallback((): Promise<boolean> => {
    if (!saveRunning.current && latestSettings.current === null) return Promise.resolve(true);
    return new Promise<boolean>((resolve) => saveWaiters.current.push(resolve));
  }, []);

  const generatePreviewAction = useCallback(async (): Promise<UserImportPreview | null> => {
    if (!(await flushSettings())) return null;
    const active = current();
    if (active?.kind !== "draft") return null;
    let generated: UserImportPreview | null = null;
    await run(
      "generating",
      () => generateImportPreview(request, active.draft.id, active.draft.etag),
      async (result, operation) => {
        if (result.status === "success") {
          generated = result.preview;
          apply({ kind: "preview", preview: result.preview });
          return true;
        }
        if (result.status === "mapping-rejected") {
          apply({ kind: "draft", draft: result.draft });
          setError("mapping-rejected");
          return false;
        }
        const recovered = await reconcile(result, operation, (next) => next.kind === "preview");
        const adopted = current();
        if (recovered && adopted?.kind === "preview") generated = adopted.preview;
        return recovered;
      },
    );
    return generated;
  }, [apply, current, flushSettings, reconcile, request, run, setError]);

  const returnToMap = useCallback(async (): Promise<boolean> => {
    const active = current();
    if (active?.kind !== "preview") return false;
    return run(
      "generating",
      () => returnPreviewToDraft(request, active.preview.id, active.preview.etag),
      async (result, operation) =>
        result.status === "success"
          ? (apply({ kind: "draft", draft: result.draft }), true)
          : reconcile(result, operation, (next) => next.kind === "draft"),
    );
  }, [apply, current, reconcile, request, run]);

  const revalidate = useCallback(async (): Promise<UserImportPreview | null> => {
    const active = current();
    if (active?.kind !== "preview") return null;
    const originId = active.preview.id;
    let revalidated: UserImportPreview | null = null;
    await run(
      "revalidating",
      () => revalidateImportPreview(request, active.preview.id, active.preview.etag),
      async (result, operation) => {
        if (result.status === "success") {
          revalidated = result.preview;
          apply({ kind: "preview", preview: result.preview });
          return true;
        }
        const recovered = await reconcile(
          result,
          operation,
          (next) => next.kind === "preview" && next.preview.id !== originId,
        );
        const adopted = current();
        if (recovered && adopted?.kind === "preview") revalidated = adopted.preview;
        return recovered;
      },
    );
    return revalidated;
  }, [apply, current, reconcile, request, run]);

  const runConfirmation = useCallback(
    (pending: PendingImportConfirmation): Promise<boolean> =>
      run(
        "confirming",
        () =>
          confirmImportPreview(request, pending.previewId, pending.etag, pending.idempotencyKey),
        async (result, operation) => {
          if (result.status === "success") {
            clearPendingImportConfirmation();
            setConfirmationResult(result.result);
            return true;
          }
          if (result.status === "failure" && result.indeterminate) {
            setError("failure");
            return false;
          }
          clearPendingImportConfirmation();
          if (result.status === "stale" || result.status === "not-confirmable") {
            await reconcile({ status: "indeterminate" }, operation, () => true);
          } else {
            setError("failure");
          }
          return false;
        },
      ),
    [reconcile, request, run, setError],
  );

  const confirm = useCallback(async (): Promise<boolean> => {
    const stored = loadPendingImportConfirmation();
    if (stored) return runConfirmation(stored);
    const active = current();
    if (
      active?.kind !== "preview" ||
      !active.preview.valid ||
      active.preview.stale ||
      active.preview.confirmed ||
      !active.preview.confirmable
    )
      return false;
    const pending = {
      previewId: active.preview.id,
      etag: active.preview.etag,
      idempotencyKey: crypto.randomUUID(),
    };
    savePendingImportConfirmation(pending);
    return runConfirmation(pending);
  }, [current, runConfirmation]);

  const replayPendingConfirmation = useCallback(async (): Promise<boolean> => {
    const pending = loadPendingImportConfirmation();
    return pending ? runConfirmation(pending) : false;
  }, [runConfirmation]);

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

export { workflowFromState };
