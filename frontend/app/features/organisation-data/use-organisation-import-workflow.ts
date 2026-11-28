import { useCallback, useEffect, useRef, useState } from "react";

import { useSession } from "../../auth/session-context";
import { useImportWorkflowRunner } from "../import-workflow/use-import-workflow-runner";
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
  clearPendingOrganisationImportConfirmation,
  loadPendingOrganisationImportConfirmation,
  savePendingOrganisationImportConfirmation,
  type PendingOrganisationImportConfirmation,
} from "./pending-confirmation";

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
type ActiveMutation = Exclude<OrganisationImportMutationStatus, "idle">;
type WorkflowError = Exclude<OrganisationImportWorkflowError, null>;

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

function stateFromWorkflow(
  workflow: OrganisationImportWorkflow,
): Exclude<OrganisationImportWorkflowState, { status: "loading" | "error" }> {
  return workflow.kind === "empty"
    ? { status: "empty" }
    : workflow.kind === "draft"
      ? { status: "draft", draft: workflow.draft }
      : { status: "preview", preview: workflow.preview };
}

function sameDecisions(left: TeamColourDecision[], right: TeamColourDecision[]): boolean {
  const tally = (decisions: TeamColourDecision[]) => {
    const result = new Map<string, number>();
    for (const decision of decisions) {
      const key = JSON.stringify([
        decision.teamName,
        decision.currentColour,
        decision.importedColour,
        decision.resolution,
      ]);
      result.set(key, (result.get(key) ?? 0) + 1);
    }
    return result;
  };
  const a = tally(left);
  const b = tally(right);
  return left.length === right.length && [...a].every(([key, count]) => b.get(key) === count);
}

// eslint-disable-next-line max-lines-per-function -- removed by organisation XState migration
export function useOrganisationImportWorkflow(): UseOrganisationImportWorkflowResult {
  const { request } = useSession();
  const [uploadIssues, setUploadIssues] = useState<OrganisationImportIssue[]>([]);
  const [confirmationResult, setConfirmationResult] =
    useState<OrganisationImportConfirmationResult | null>(null);
  const confirmedResult = useRef<OrganisationImportConfirmationResult | null>(null);
  const changedDraftOrigin = useRef<{ id: string; etag: string } | null>(null);

  const load = useCallback(() => loadOrganisationImportWorkflow(request), [request]);
  const onAdopt = useCallback((next: OrganisationImportWorkflow) => {
    const supersedesConfirmation = (previewId: string) =>
      next.kind === "draft" || (next.kind === "preview" && next.preview.id !== previewId);
    const inMemory = confirmedResult.current;
    if (inMemory !== null && supersedesConfirmation(inMemory.previewId)) {
      confirmedResult.current = null;
      setConfirmationResult(null);
    }
    const stored = loadOrganisationImportConfirmationResult();
    if (stored !== null && supersedesConfirmation(stored.previewId)) {
      clearOrganisationImportConfirmationResult();
    }
  }, []);
  const runner = useImportWorkflowRunner<
    OrganisationImportDraft,
    OrganisationImportPreview,
    ActiveMutation,
    WorkflowError
  >({
    load,
    hasPendingConfirmation: () => loadPendingOrganisationImportConfirmation() !== null,
    toState: stateFromWorkflow,
    onAdopt,
  });
  const { state, mutation, error, current, apply, setError, reload, run, reconcile } = runner;

  useEffect(() => {
    const origin = changedDraftOrigin.current;
    if (origin === null) return;
    if (error === "failure") {
      if (
        state.status === "draft" &&
        state.draft.id === origin.id &&
        state.draft.etag === origin.etag
      ) {
        setError("draft-changed");
      }
      changedDraftOrigin.current = null;
    } else if (mutation === "idle") {
      changedDraftOrigin.current = null;
    }
  }, [error, mutation, setError, state]);

  const upload = useCallback(
    (file: File, strategy: OrganisationExistingEmailStrategy) => {
      const origin = current();
      return run(
        "uploading",
        () => {
          setUploadIssues([]);
          return createOrganisationImportDraft(request, file, strategy);
        },
        async (result, operation) => {
          if (result.status === "success") {
            setUploadIssues([]);
            apply({ kind: "draft", draft: result.draft });
            return true;
          }
          if (result.status === "upload-rejected") {
            setUploadIssues(result.issues);
            setError("upload-rejected");
            return false;
          }
          return reconcile(
            result,
            operation,
            (next) =>
              next.kind === "draft" &&
              (origin?.kind !== "draft" || next.draft.id !== origin.draft.id),
          );
        },
      );
    },
    [apply, current, reconcile, request, run, setError],
  );

  const saveResolutions = useCallback(
    (strategy: OrganisationExistingEmailStrategy, decisions: TeamColourDecision[]) => {
      const active = current();
      if (active?.kind !== "draft") return Promise.resolve(false);
      return run(
        "saving",
        () =>
          updateOrganisationImportResolutions(
            request,
            active.draft.id,
            active.draft.etag,
            strategy,
            decisions,
          ),
        async (result, operation) =>
          result.status === "success"
            ? (apply({ kind: "draft", draft: result.draft }), true)
            : reconcile(
                result,
                operation,
                (next) =>
                  next.kind === "draft" &&
                  next.draft.id === active.draft.id &&
                  next.draft.etag !== active.draft.etag &&
                  next.draft.existingEmailStrategy === strategy &&
                  sameDecisions(next.draft.teamColourDecisions, decisions),
              ),
      );
    },
    [apply, current, reconcile, request, run],
  );

  const generatePreview = useCallback(async (): Promise<OrganisationImportPreview | null> => {
    const active = current();
    if (active?.kind !== "draft") return null;
    let generated: OrganisationImportPreview | null = null;
    await run(
      "generating",
      () => generateOrganisationImportPreview(request, active.draft.id, active.draft.etag),
      async (result, operation) => {
        if (result.status === "success") {
          generated = result.preview;
          apply({ kind: "preview", preview: result.preview });
          return true;
        }
        if (result.status === "draft-invalid") {
          apply({ kind: "draft", draft: result.draft });
          setError("draft-invalid");
          return false;
        }
        if (result.status === "changed") {
          changedDraftOrigin.current = { id: active.draft.id, etag: active.draft.etag };
        }
        const recovered = await reconcile(result, operation, (next) => next.kind === "preview");
        const adopted = current();
        if (recovered && adopted?.kind === "preview") generated = adopted.preview;
        return recovered;
      },
    );
    return generated;
  }, [apply, current, reconcile, request, run, setError]);

  const returnToDraft = useCallback(async (): Promise<OrganisationImportDraft | null> => {
    const active = current();
    if (active?.kind !== "preview") return null;
    let returned: OrganisationImportDraft | null = null;
    await run(
      "generating",
      () => returnOrganisationPreviewToDraft(request, active.preview.id, active.preview.etag),
      async (result, operation) => {
        if (result.status === "success") {
          returned = result.draft;
          apply({ kind: "draft", draft: result.draft });
          return true;
        }
        const recovered = await reconcile(result, operation, (next) => next.kind === "draft");
        const adopted = current();
        if (recovered && adopted?.kind === "draft") returned = adopted.draft;
        return recovered;
      },
    );
    return returned;
  }, [apply, current, reconcile, request, run]);

  const revalidate = useCallback(async (): Promise<Exclude<
    OrganisationImportWorkflow,
    { kind: "empty" }
  > | null> => {
    const active = current();
    if (active?.kind !== "preview") return null;
    let next: Exclude<OrganisationImportWorkflow, { kind: "empty" }> | null = null;
    await run(
      "revalidating",
      () => revalidateOrganisationImportPreview(request, active.preview.id, active.preview.etag),
      async (result, operation) => {
        if (result.status === "success") {
          next = result.workflow;
          apply(result.workflow);
          return true;
        }
        const recovered = await reconcile(
          result,
          operation,
          (candidate) =>
            candidate.kind === "draft" ||
            (candidate.kind === "preview" && candidate.preview.id !== active.preview.id),
        );
        const adopted = current();
        if (recovered && adopted?.kind !== "empty" && adopted !== null) next = adopted;
        return recovered;
      },
    );
    return next;
  }, [apply, current, reconcile, request, run]);

  const runConfirmation = useCallback(
    (pending: PendingOrganisationImportConfirmation): Promise<boolean> => {
      if (confirmedResult.current !== null) return Promise.resolve(false);
      return run(
        "confirming",
        () =>
          confirmOrganisationImportPreview(
            request,
            pending.previewId,
            pending.etag,
            pending.idempotencyKey,
          ),
        async (result, operation) => {
          if (result.status === "success") {
            saveOrganisationImportConfirmationResult(result.result);
            clearPendingOrganisationImportConfirmation();
            confirmedResult.current = result.result;
            setConfirmationResult(result.result);
            await reconcile({ status: "indeterminate" }, operation, () => true);
            return true;
          }
          if (result.status === "failure" && result.indeterminate) {
            setError("failure");
            return false;
          }
          clearPendingOrganisationImportConfirmation();
          if (result.status === "stale" || result.status === "not-confirmable") {
            await reconcile({ status: "indeterminate" }, operation, () => true);
          } else {
            setError("failure");
          }
          return false;
        },
      );
    },
    [reconcile, request, run, setError],
  );

  const confirm = useCallback(() => {
    if (state.status === "error" || confirmedResult.current !== null) return Promise.resolve(false);
    const existing = loadPendingOrganisationImportConfirmation();
    if (existing) return runConfirmation(existing);
    const active = current();
    if (
      active?.kind !== "preview" ||
      !active.preview.valid ||
      active.preview.stale ||
      active.preview.confirmed ||
      !active.preview.confirmable
    )
      return Promise.resolve(false);
    const pending = {
      previewId: active.preview.id,
      etag: active.preview.etag,
      idempotencyKey: crypto.randomUUID(),
    };
    savePendingOrganisationImportConfirmation(pending);
    return runConfirmation(pending);
  }, [current, runConfirmation, state.status]);

  const replayPendingConfirmation = useCallback(() => {
    if (state.status === "loading") return Promise.resolve(false);
    const pending = loadPendingOrganisationImportConfirmation();
    return pending ? runConfirmation(pending) : Promise.resolve(false);
  }, [runConfirmation, state.status]);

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
