import { useCallback, useEffect, useRef, useState } from "react";

import { useSession } from "../../auth/session-context";
import { confirmOrganisationImportPreview, createOrganisationImportDraft, generateOrganisationImportPreview, loadOrganisationImportWorkflow, revalidateOrganisationImportPreview, returnOrganisationPreviewToDraft, updateOrganisationImportResolutions, type OrganisationMutationFailure } from "./api";
import { clearOrganisationImportConfirmationResult, loadOrganisationImportConfirmationResult, saveOrganisationImportConfirmationResult } from "./confirmation-result";
import type { OrganisationExistingEmailStrategy, OrganisationImportConfirmationResult, OrganisationImportDraft, OrganisationImportIssue, OrganisationImportPreview, OrganisationImportWorkflow, TeamColourDecision } from "./model";
import { clearPendingOrganisationImportConfirmation, loadPendingOrganisationImportConfirmation, savePendingOrganisationImportConfirmation, type PendingOrganisationImportConfirmation } from "./pending-confirmation";

export type OrganisationImportWorkflowState = { status: "loading" } | { status: "empty" } | { status: "draft"; draft: OrganisationImportDraft } | { status: "preview"; preview: OrganisationImportPreview } | { status: "error"; workflow: OrganisationImportWorkflow | null };
export type OrganisationImportMutationStatus = "idle" | "uploading" | "saving" | "generating" | "revalidating" | "confirming";
export type OrganisationImportWorkflowError = "failure" | "upload-rejected" | "draft-invalid" | "draft-changed" | null;
export type UseOrganisationImportWorkflowResult = { state: OrganisationImportWorkflowState; mutation: OrganisationImportMutationStatus; error: OrganisationImportWorkflowError; uploadIssues: OrganisationImportIssue[]; confirmationResult: OrganisationImportConfirmationResult | null; reload: () => Promise<boolean>; upload: (file: File, strategy: OrganisationExistingEmailStrategy) => Promise<boolean>; saveResolutions: (strategy: OrganisationExistingEmailStrategy, decisions: TeamColourDecision[]) => Promise<boolean>; generatePreview: () => Promise<OrganisationImportPreview | null>; returnToDraft: () => Promise<OrganisationImportDraft | null>; revalidate: () => Promise<Exclude<OrganisationImportWorkflow, { kind: "empty" }> | null>; confirm: () => Promise<boolean>; replayPendingConfirmation: () => Promise<boolean> };
function state(workflow: OrganisationImportWorkflow): OrganisationImportWorkflowState { return workflow.kind === "empty" ? { status: "empty" } : workflow.kind === "draft" ? { status: "draft", draft: workflow.draft } : { status: "preview", preview: workflow.preview }; }
function sameDecisions(left: TeamColourDecision[], right: TeamColourDecision[]): boolean {
  const counts = (decisions: TeamColourDecision[]) => new Map(decisions.map((decision) => [JSON.stringify([decision.teamName, decision.currentColour, decision.importedColour, decision.resolution]), 0])).entries();
  const tally = (decisions: TeamColourDecision[]) => {
    const result = new Map<string, number>();
    for (const decision of decisions) {
      const key = JSON.stringify([decision.teamName, decision.currentColour, decision.importedColour, decision.resolution]);
      result.set(key, (result.get(key) ?? 0) + 1);
    }
    return result;
  };
  const a = tally(left), b = tally(right);
  return left.length === right.length && [...counts(left)].every(([key]) => a.get(key) === b.get(key));
}

export function useOrganisationImportWorkflow(): UseOrganisationImportWorkflowResult {
  const { request } = useSession();
  const [currentState, setCurrentState] = useState<OrganisationImportWorkflowState>({ status: "loading" });
  const [mutation, setMutation] = useState<OrganisationImportMutationStatus>("idle");
  const [error, setError] = useState<OrganisationImportWorkflowError>(null);
  const [uploadIssues, setUploadIssues] = useState<OrganisationImportIssue[]>([]);
  const [confirmationResult, setConfirmationResult] = useState<OrganisationImportConfirmationResult | null>(null);
  const mounted = useRef(false), generation = useRef(0), workflow = useRef<OrganisationImportWorkflow | null>(null), transition = useRef(false), confirmedResult = useRef<OrganisationImportConfirmationResult | null>(null);
  const apply = useCallback((next: OrganisationImportWorkflow) => {
    const confirmed = confirmedResult.current;
    const stored = loadOrganisationImportConfirmationResult();
    const supersedesConfirmation = (previewId: string) => next.kind === "draft"
      || (next.kind === "preview" && next.preview.id !== previewId);
    if (confirmed !== null && supersedesConfirmation(confirmed.previewId)) {
      confirmedResult.current = null;
      setConfirmationResult(null);
    }
    if (stored !== null && supersedesConfirmation(stored.previewId)) clearOrganisationImportConfirmationResult();
    workflow.current = next;
    setCurrentState(state(next));
    setError(null);
  }, []);
  const rediscover = useCallback(async (operation: number): Promise<boolean> => { const result = await loadOrganisationImportWorkflow(request); if (!mounted.current || generation.current !== operation) return false; if (result.status === "success") { apply(result.workflow); return true; } setCurrentState({ status: "error", workflow: workflow.current }); setError("failure"); return false; }, [apply, request]);
  const reload = useCallback(async (): Promise<boolean> => { const operation = ++generation.current; if (mounted.current) { setCurrentState({ status: "loading" }); setError(null); } return rediscover(operation); }, [rediscover]);
  useEffect(() => { mounted.current = true; void rediscover(++generation.current); return () => { mounted.current = false; }; }, [rediscover]);
  const reconcile = useCallback(async (result: OrganisationMutationFailure, operation: number, provesTransition: (next: OrganisationImportWorkflow) => boolean): Promise<boolean> => {
    if (result.status !== "changed" && result.status !== "indeterminate") {
      if (mounted.current && generation.current === operation) setError("failure");
      return false;
    }
    const recovered = await loadOrganisationImportWorkflow(request);
    if (!mounted.current || generation.current !== operation) return false;
    if (recovered.status !== "success") {
      setCurrentState({ status: "error", workflow: workflow.current });
      setError("failure");
      return false;
    }
    apply(recovered.workflow);
    if (result.status === "changed") {
      setError("failure");
      return false;
    }
    if (provesTransition(recovered.workflow)) return true;
    setError("failure");
    return false;
  }, [apply, request]);
  const run = useCallback(async <T,>(status: OrganisationImportMutationStatus, action: () => Promise<T>, settle: (result: T, operation: number) => Promise<boolean>) => { if (currentState.status === "error" || transition.current || loadPendingOrganisationImportConfirmation() !== null) return false; transition.current = true; const operation = ++generation.current; setMutation(status); setError(null); try { const result = await action(); if (!mounted.current || generation.current !== operation) return false; return settle(result, operation); } finally { transition.current = false; if (mounted.current && generation.current === operation) setMutation("idle"); } }, [currentState.status]);
  const upload = useCallback((file: File, strategy: OrganisationExistingEmailStrategy) => { const origin = workflow.current; return run("uploading", () => { setUploadIssues([]); return createOrganisationImportDraft(request, file, strategy); }, async (result, operation) => { if (result.status === "success") { setUploadIssues([]); apply({ kind: "draft", draft: result.draft }); return true; } if (result.status === "upload-rejected") { setUploadIssues(result.issues); setError("upload-rejected"); return false; } return reconcile(result, operation, (next) => next.kind === "draft" && (origin?.kind !== "draft" || next.draft.id !== origin.draft.id)); }); }, [apply, reconcile, request, run]);
  const saveResolutions = useCallback((strategy: OrganisationExistingEmailStrategy, decisions: TeamColourDecision[]) => { const current = workflow.current; if (current?.kind !== "draft") return Promise.resolve(false); return run("saving", () => updateOrganisationImportResolutions(request, current.draft.id, current.draft.etag, strategy, decisions), async (result, operation) => result.status === "success" ? (apply({ kind: "draft", draft: result.draft }), true) : reconcile(result, operation, (next) => next.kind === "draft" && next.draft.id === current.draft.id && next.draft.etag !== current.draft.etag && next.draft.existingEmailStrategy === strategy && sameDecisions(next.draft.teamColourDecisions, decisions))); }, [apply, reconcile, request, run]);
  const generatePreview = useCallback(async () => {
    const current = workflow.current;
    if (current?.kind !== "draft") return null;
    let generated: OrganisationImportPreview | null = null;
    await run("generating", () => generateOrganisationImportPreview(request, current.draft.id, current.draft.etag),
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
        const recovered = await reconcile(result, operation, (next) => next.kind === "preview");
        if (!mounted.current || generation.current !== operation) return false;
        if (recovered && workflow.current?.kind === "preview") generated = workflow.current.preview;
        if (result.status === "changed" && workflow.current?.kind === "draft"
          && workflow.current.draft.id === current.draft.id && workflow.current.draft.etag === current.draft.etag) {
          setError("draft-changed");
        }
        return recovered;
      });
    return generated;
  }, [apply, reconcile, request, run]);
  const returnToDraft = useCallback(async (): Promise<OrganisationImportDraft | null> => { const current = workflow.current; if (current?.kind !== "preview") return null; let returned: OrganisationImportDraft | null = null; await run("generating", () => returnOrganisationPreviewToDraft(request, current.preview.id, current.preview.etag), async (result, operation) => { if (result.status === "success") { returned = result.draft; apply({ kind: "draft", draft: result.draft }); return true; } const recovered = await reconcile(result, operation, (next) => next.kind === "draft"); if (recovered && workflow.current?.kind === "draft") returned = workflow.current.draft; return recovered; }); return returned; }, [apply, reconcile, request, run]);
  const revalidate = useCallback(async (): Promise<Exclude<OrganisationImportWorkflow, { kind: "empty" }> | null> => { const current = workflow.current; if (current?.kind !== "preview") return null; let next: Exclude<OrganisationImportWorkflow, { kind: "empty" }> | null = null; await run("revalidating", () => revalidateOrganisationImportPreview(request, current.preview.id, current.preview.etag), async (result, operation) => { if (result.status === "success") { next = result.workflow; apply(result.workflow); return true; } const recovered = await reconcile(result, operation, (candidate) => candidate.kind === "draft" || (candidate.kind === "preview" && candidate.preview.id !== current.preview.id)); if (recovered && workflow.current?.kind !== "empty") next = workflow.current; return recovered; }); return next; }, [apply, reconcile, request, run]);
  const runConfirmation = useCallback(async (pending: PendingOrganisationImportConfirmation): Promise<boolean> => { if (currentState.status === "error" || transition.current || confirmedResult.current !== null) return false; transition.current = true; const operation = ++generation.current; setMutation("confirming"); setError(null); try { const result = await confirmOrganisationImportPreview(request, pending.previewId, pending.etag, pending.idempotencyKey); if (!mounted.current || generation.current !== operation) return false; if (result.status === "success") { saveOrganisationImportConfirmationResult(result.result); clearPendingOrganisationImportConfirmation(); confirmedResult.current = result.result; setConfirmationResult(result.result); await rediscover(operation); return true; } if (result.status === "failure" && result.indeterminate) { setError("failure"); return false; } clearPendingOrganisationImportConfirmation(); if (result.status === "stale" || result.status === "not-confirmable") await rediscover(operation); else setError("failure"); return false; } finally { transition.current = false; if (mounted.current && generation.current === operation) setMutation("idle"); } }, [currentState.status, rediscover, request]);
  const confirm = useCallback(() => { if (currentState.status === "error" || transition.current || confirmedResult.current !== null) return Promise.resolve(false); const existing = loadPendingOrganisationImportConfirmation(); if (existing) return runConfirmation(existing); const current = workflow.current; if (current?.kind !== "preview" || !current.preview.valid || current.preview.stale || current.preview.confirmed || !current.preview.confirmable) return Promise.resolve(false); const pending = { previewId: current.preview.id, etag: current.preview.etag, idempotencyKey: crypto.randomUUID() }; savePendingOrganisationImportConfirmation(pending); return runConfirmation(pending); }, [currentState.status, runConfirmation]);
  const replayPendingConfirmation = useCallback(() => { if (currentState.status === "loading") return Promise.resolve(false); const pending = loadPendingOrganisationImportConfirmation(); return pending ? runConfirmation(pending) : Promise.resolve(false); }, [currentState.status, runConfirmation]);
  return { state: currentState, mutation, error, uploadIssues, confirmationResult, reload, upload, saveResolutions, generatePreview, returnToDraft, revalidate, confirm, replayPendingConfirmation };
}
