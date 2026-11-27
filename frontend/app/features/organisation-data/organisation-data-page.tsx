import { Alert, Box, Button, CircularProgress, Paper, Stack, Typography } from "@mui/material";
import { useCallback, useEffect, useRef, useState, type ReactElement } from "react";

import { zOrganisationImportPreviewResponse, zOrganisationImportPreviewSummary } from "../../api/generated/zod.gen";
import { parseApiResponse } from "../../api/parse-response";
import { useSession } from "../../auth/session-context";
import { PageHeader } from "../../components/page-header";
import { exportOrganisation } from "./api";
import { clearOrganisationImportConfirmationResult, loadOrganisationImportConfirmationResult,
  saveOrganisationImportConfirmationResult } from "./confirmation-result";
import type { OrganisationExistingEmailStrategy, OrganisationImportPreview } from "./model";
import { OrganisationCatalogueReview } from "./organisation-catalogue-review";
import { OrganisationImportConfirm } from "./organisation-import-confirm";
import { OrganisationImportStaleAlert } from "./organisation-import-stale-alert";
import { OrganisationImportStepper } from "./organisation-import-stepper";
import { OrganisationImportSummary } from "./organisation-import-summary";
import { OrganisationImportUpload } from "./organisation-import-upload";
import { OrganisationPositionsReview } from "./organisation-positions-review";
import { OrganisationPeopleReview } from "./organisation-people-review";
import { loadPendingOrganisationImportConfirmation } from "./pending-confirmation";
import { TeamColourResolutionStep } from "./team-colour-resolution-step";
import { useOrganisationImportWorkflow } from "./use-organisation-import-workflow";

type ReviewStep = "catalogues" | "people" | "positions" | "confirm";
type Navigation = { previewId: string; step: ReviewStep };
type ConfirmationSummary = { previewId: OrganisationImportPreview["id"] }
  & Pick<OrganisationImportPreview["summary"], "noChangePeople" | "skippedPeople">;

const navigationKey = "organisation-import.navigation";
const confirmationSummaryKey = "organisation-import.confirmation-summary";
const reviewStepValues: ReviewStep[] = ["catalogues", "people", "positions", "confirm"];
const confirmationSummarySchema = zOrganisationImportPreviewSummary
  .pick({ noChangePeople: true, skippedPeople: true })
  .extend({ previewId: zOrganisationImportPreviewResponse.shape.id });

function record(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

function loadNavigation(previewId: string): ReviewStep | null {
  const serialized = sessionStorage.getItem(navigationKey);
  if (serialized === null) return null;
  try {
    const value: unknown = JSON.parse(serialized);
    if (record(value) && Object.keys(value).length === 2 && value.previewId === previewId
      && typeof value.step === "string" && reviewStepValues.includes(value.step as ReviewStep)) {
      return value.step as ReviewStep;
    }
  } catch {
    // Convenience navigation is discarded when it cannot be trusted.
  }
  sessionStorage.removeItem(navigationKey);
  return null;
}

function saveNavigation(previewId: string, step: ReviewStep): void {
  sessionStorage.setItem(navigationKey, JSON.stringify({ previewId, step } satisfies Navigation));
}

function clearNavigation(): void {
  sessionStorage.removeItem(navigationKey);
}

function saveConfirmationSummary(preview: OrganisationImportPreview): void {
  const value: ConfirmationSummary = { previewId: preview.id, noChangePeople: preview.summary.noChangePeople,
    skippedPeople: preview.summary.skippedPeople };
  sessionStorage.setItem(confirmationSummaryKey, JSON.stringify(value));
}

function loadConfirmationSummary(previewId: string): ConfirmationSummary | null {
  const serialized = sessionStorage.getItem(confirmationSummaryKey);
  if (serialized === null) return null;
  try {
    const value: unknown = JSON.parse(serialized);
    const summary = parseApiResponse(confirmationSummarySchema, value);
    // Stored preview fields must belong to this receipt and contain no unrelated data.
    if (summary !== null && summary.previewId === previewId && record(value)
      && Object.keys(value).length === Object.keys(summary).length) {
      return summary;
    }
  } catch {
    // Corrupt presentation-only recovery state is discarded.
  }
  sessionStorage.removeItem(confirmationSummaryKey);
  return null;
}

function clearConfirmationSummary(): void {
  sessionStorage.removeItem(confirmationSummaryKey);
}

function hasCatalogueReview(preview: OrganisationImportPreview): boolean {
  return Object.values(preview.catalogues).some((rows) => rows.length > 0);
}

function reviewSteps(preview: OrganisationImportPreview): ReviewStep[] {
  const steps: ReviewStep[] = [];
  if (hasCatalogueReview(preview)) steps.push("catalogues");
  steps.push("people", "positions");
  if (!preview.confirmed && (preview.confirmable || (preview.valid && preview.stale))) steps.push("confirm");
  return steps;
}

function clampReviewStep(preview: OrganisationImportPreview, requested: ReviewStep | null): ReviewStep {
  const permitted = reviewSteps(preview);
  return requested !== null && permitted.includes(requested) ? requested : permitted[0];
}

function EntrySections({ exporting, exportError, importBusy, onExport, onChooseFile }: { exporting: boolean;
  exportError: boolean; importBusy: boolean; onExport: () => void; onChooseFile: () => void }): ReactElement {
  return <Stack spacing={2.5}>
    <Paper component="section" elevation={0} sx={{ border: "1px solid", borderColor: "divider", p: { xs: 2.5, sm: 4 } }}>
      <Stack spacing={1.5}>
        <Typography component="h2" variant="h5">Download organisation JSON</Typography>
        <Typography color="text.secondary">Download teams, job roles, and people as a portable JSON document. Login identities are excluded, so people may need relinking after import.</Typography>
        <Box><Button disabled={exporting} onClick={onExport} variant="outlined">{exporting ? "Exporting…" : "Export JSON"}</Button></Box>
        {exportError && <Alert severity="error">We couldn’t export organisation data. Try again.</Alert>}
      </Stack>
    </Paper>
    <Paper component="section" elevation={0} sx={{ border: "1px solid", borderColor: "divider", p: { xs: 2.5, sm: 4 } }}>
      <Stack spacing={1.5}>
        <Typography component="h2" variant="h5">Import organisation JSON</Typography>
        <Typography color="text.secondary">Import merges organisation data without deleting omitted records.</Typography>
        <Box><Button disabled={importBusy} onClick={onChooseFile} variant="contained">Choose JSON file</Button></Box>
      </Stack>
    </Paper>
  </Stack>;
}

function GenerationFailure({ onReload, onRetry }: { onReload: () => void; onRetry: () => void }): ReactElement {
  return <Alert severity="error" action={<Stack direction="row" spacing={1}><Button onClick={onRetry}>Retry review</Button>
    <Button onClick={onReload}>Reload draft</Button></Stack>}>
    We couldn’t prepare the import review. Retry with the current draft or reload it.
  </Alert>;
}

export function OrganisationDataPage(): ReactElement {
  const { request } = useSession();
  const workflow = useOrganisationImportWorkflow();
  const [exporting, setExporting] = useState(false);
  const [exportError, setExportError] = useState(false);
  const [replacementMode, setReplacementMode] = useState(false);
  const [navigation, setNavigation] = useState<Navigation | null>(null);
  const [draftEdit, setDraftEdit] = useState<{ kind: "returning"; previewId: string }
    | { kind: "editing"; draftId: string } | null>(null);
  const [recovering, setRecovering] = useState(false);
  const [recoveryFailed, setRecoveryFailed] = useState(false);
  const [recoveryNotice, setRecoveryNotice] = useState(false);
  const [recoveryStarted, setRecoveryStarted] = useState(false);
  const generationAttempted = useRef<string | null>(null);
  const recoveryAttempted = useRef<string | null>(null);
  const [recoveryPendingKey] = useState(() => {
    const pending = loadPendingOrganisationImportConfirmation();
    return pending === null ? null
      : `${pending.previewId}:${pending.etag}:${pending.idempotencyKey}`;
  });
  const content = useRef<HTMLDivElement>(null);
  const [generation, setGeneration] = useState<{ draftId: string; status: "generating" | "failed" } | null>(null);
  const draft = workflow.state.status === "draft" ? workflow.state.draft : null;
  const preview = workflow.state.status === "preview" ? workflow.state.preview : undefined;
  const hasExistingWorkflow = workflow.state.status === "draft" || workflow.state.status === "preview";
  const pendingConfirmation = loadPendingOrganisationImportConfirmation();
  const pendingConfirmationKey = pendingConfirmation === null ? null
    : `${pendingConfirmation.previewId}:${pendingConfirmation.etag}:${pendingConfirmation.idempotencyKey}`;
  const recoveryRequired = workflow.confirmationResult === null && pendingConfirmationKey !== null
    && pendingConfirmationKey === recoveryPendingKey;
  const replayPendingConfirmation = workflow.replayPendingConfirmation;
  const workflowStatus = workflow.state.status;
  const workflowIdentity = workflow.state.status === "draft" ? `draft:${workflow.state.draft.id}:${workflow.state.draft.etag}`
    : workflow.state.status === "preview" ? `preview:${workflow.state.preview.id}:${workflow.state.preview.etag}`
      : workflow.state.status;
  const requestedStep = preview
    ? (navigation?.previewId === preview.id ? navigation.step : loadNavigation(preview.id)) : null;
  const currentStep = preview && !preview.confirmed && workflow.confirmationResult === null
    ? clampReviewStep(preview, requestedStep) : null;
  const storedResult = loadOrganisationImportConfirmationResult();
  const recoveredResult = workflow.state.status === "empty" ? storedResult
    : preview?.confirmed && storedResult?.previewId === preview.id ? storedResult : null;
  const summaryResult = workflow.confirmationResult ?? recoveredResult;
  const storedSummary = summaryResult === null ? null : loadConfirmationSummary(summaryResult.previewId);
  const matchingPreview = summaryResult !== null && preview?.id === summaryResult.previewId ? preview : undefined;
  const summaryCounts = { noChangePeople: storedSummary?.noChangePeople
      ?? matchingPreview?.summary.noChangePeople ?? 0,
    skippedPeople: storedSummary?.skippedPeople ?? matchingPreview?.summary.skippedPeople ?? 0 };
  const focusIdentity = replacementMode ? "replacement" : summaryResult ? `summary:${summaryResult.previewId}`
    : preview ? `${preview.id}:${currentStep}` : workflowIdentity;

  const generatePreview = useCallback(async (draftId: string): Promise<void> => {
    generationAttempted.current = draftId;
    setGeneration({ draftId, status: "generating" });
    if (await workflow.generatePreview() === null) setGeneration({ draftId, status: "failed" });
  }, [workflow]);

  useEffect(() => {
    if (draft === null || !draft.resolutionsComplete || draftEdit !== null
      || generationAttempted.current === draft.id) return;
    void generatePreview(draft.id);
  }, [draftEdit, draft, generatePreview]);

  useEffect(() => {
    const heading = content.current?.querySelector<HTMLElement>("h2");
    if (heading) { heading.setAttribute("tabindex", "-1"); heading.focus(); }
  }, [focusIdentity]);

  useEffect(() => {
    if (summaryResult !== null || preview?.confirmed) clearNavigation();
  }, [preview?.confirmed, summaryResult]);

  useEffect(() => {
    if (workflow.confirmationResult !== null) {
      saveOrganisationImportConfirmationResult(workflow.confirmationResult);
    }
  }, [workflow.confirmationResult]);

  useEffect(() => {
    if (workflow.state.status === "draft") {
      clearConfirmationSummary();
      clearOrganisationImportConfirmationResult();
      return;
    }
    if (workflow.state.status === "preview" && !workflow.state.preview.confirmed) {
      loadConfirmationSummary(workflow.state.preview.id);
      const result = loadOrganisationImportConfirmationResult();
      if (result !== null && result.previewId !== workflow.state.preview.id) {
        clearOrganisationImportConfirmationResult();
      }
    }
  }, [workflowIdentity, workflow.state]);

  useEffect(() => {
    if (!recoveryRequired || (workflowStatus === "loading" || workflowStatus === "error") || pendingConfirmationKey === null
      || recoveryAttempted.current === pendingConfirmationKey) return;
    recoveryAttempted.current = pendingConfirmationKey;
    let cancelled = false;
    void Promise.resolve().then(async () => {
      if (cancelled) return;
      setRecoveryStarted(true);
      setRecovering(true);
      setRecoveryFailed(false);
      setRecoveryNotice(false);
      try {
        const replayed = await replayPendingConfirmation();
        if (!cancelled) {
          const pendingRemains = loadPendingOrganisationImportConfirmation() !== null;
          setRecoveryFailed(!replayed && pendingRemains);
          setRecoveryNotice(!replayed && !pendingRemains);
        }
      } catch {
        if (!cancelled) {
          const pendingRemains = loadPendingOrganisationImportConfirmation() !== null;
          setRecoveryFailed(pendingRemains);
          setRecoveryNotice(!pendingRemains);
        }
      } finally {
        if (!cancelled) setRecovering(false);
      }
    });
    return () => { cancelled = true; };
  }, [pendingConfirmationKey, recoveryRequired, replayPendingConfirmation, workflowStatus]);

  function remember(previewId: string, step: ReviewStep): void {
    saveNavigation(previewId, step);
    setNavigation({ previewId, step });
  }

  function replaceJson(): void {
    clearNavigation();
    setNavigation(null);
    setReplacementMode(true);
  }

  async function changeImportSettings(): Promise<void> {
    if (preview === undefined) return;
    setDraftEdit({ kind: "returning", previewId: preview.id });
    const returned = await workflow.returnToDraft();
    if (returned === null) { setDraftEdit(null); return; }
    clearNavigation();
    setNavigation(null);
    setDraftEdit({ kind: "editing", draftId: returned.id });
  }

  async function regenerate(): Promise<boolean> {
    const regenerated = await workflow.revalidate();
    if (regenerated === null) return false;
    clearNavigation();
    setNavigation(null);
    if (regenerated.kind === "draft") return true;
    if (regenerated.preview.id === preview?.id) return false;
    remember(regenerated.preview.id, clampReviewStep(regenerated.preview, null));
    return true;
  }

  async function retryRecovery(): Promise<void> {
    if (recovering) return;
    setRecovering(true);
    setRecoveryFailed(false);
    setRecoveryNotice(false);
    try {
      const replayed = await workflow.replayPendingConfirmation();
      const pendingRemains = loadPendingOrganisationImportConfirmation() !== null;
      setRecoveryFailed(!replayed && pendingRemains);
      setRecoveryNotice(!replayed && !pendingRemains);
    } catch {
      const pendingRemains = loadPendingOrganisationImportConfirmation() !== null;
      setRecoveryFailed(pendingRemains);
      setRecoveryNotice(!pendingRemains);
    }
    finally { setRecovering(false); }
  }

  async function reloadAfterRecoveryFailure(): Promise<void> {
    if (await workflow.reload()) setRecoveryNotice(false);
  }

  async function download(): Promise<void> {
    if (exporting) return;
    setExporting(true);
    setExportError(false);
    const result = await exportOrganisation(request);
    if (result.status !== "success") { setExportError(true); setExporting(false); return; }
    const url = URL.createObjectURL(result.blob);
    const link = document.createElement("a");
    link.href = url;
    link.download = result.filename;
    document.body.append(link);
    link.click();
    link.remove();
    URL.revokeObjectURL(url);
    setExporting(false);
  }

  async function upload(file: File, strategy: "ERROR" | "SKIP" | "REPLACE"): Promise<void> {
    if (await workflow.upload(file, strategy)) {
      clearConfirmationSummary();
      clearOrganisationImportConfirmationResult();
      setDraftEdit(null);
      setRecoveryNotice(false);
      setReplacementMode(false);
    }
  }

  async function continueWithColours(decisions: Parameters<typeof workflow.saveResolutions>[1], strategy: OrganisationExistingEmailStrategy): Promise<void> {
    if (await workflow.saveResolutions(strategy, decisions)) {
      setDraftEdit(null);
      await generatePreview(draft?.id ?? "");
    }
  }

  function confirmImport(): void {
    if (preview === undefined) return;
    saveConfirmationSummary(preview);
    void workflow.confirm();
  }

  let importContent: ReactElement;
  if (recoveryRequired) {
    importContent = workflowStatus === "error"
      ? <Alert severity="error" action={<Button onClick={() => void workflow.reload()}>Retry loading workflow</Button>}>
          We couldn’t load the organisation import workflow. Your saved confirmation is retained; retry loading to recover it safely.
        </Alert>
      : recovering || !recoveryStarted
      ? <Stack direction="row" spacing={2} sx={{ alignItems: "center" }}><CircularProgress size={24} />
          <Typography>Recovering organisation import confirmation…</Typography></Stack>
      : <Alert severity="error" action={<Button disabled={recovering} onClick={() => void retryRecovery()}>
          Retry confirmation
        </Button>}>
          {recoveryFailed ? "We couldn’t determine whether the import completed. Retry safely with the same confirmation key."
            : "Recovering the organisation import confirmation."}
        </Alert>;
  } else if (workflow.state.status === "loading") {
    importContent = <Stack direction="row" spacing={2} sx={{ alignItems: "center" }}><CircularProgress size={24} />
      <Typography>Loading organisation import workflow…</Typography></Stack>;
  } else if (workflow.state.status === "error") {
    importContent = <Alert severity="error" action={<Button onClick={() => void workflow.reload()}>Try again</Button>}>
      We couldn’t load the organisation import workflow. Your last safe view has not been changed.
    </Alert>;
  } else if (replacementMode) {
    importContent = <><OrganisationImportStepper currentStep="upload" />
      <OrganisationImportUpload busy={workflow.mutation !== "idle"} issues={workflow.uploadIssues}
        onCancelReplacement={() => setReplacementMode(false)} onUpload={upload} key={workflowIdentity} replacement /></>;
  } else if (summaryResult !== null) {
    importContent = <><OrganisationImportStepper currentStep="summary" />
      <OrganisationImportSummary noChangePeople={summaryCounts.noChangePeople} onImportAnother={replaceJson}
        result={summaryResult} skippedPeople={summaryCounts.skippedPeople} /></>;
  } else if (preview?.confirmed) {
    importContent = <><OrganisationImportStepper currentStep="summary" />
      <OrganisationImportSummary result={null} noChangePeople={0} skippedPeople={0} onImportAnother={replaceJson} /></>;
  } else if (workflow.state.status === "empty") {
    importContent = <><OrganisationImportStepper currentStep="upload" />
      <OrganisationImportUpload busy={workflow.mutation !== "idle"} issues={workflow.uploadIssues}
        onUpload={upload} key={workflowIdentity} /></>;
  } else if (draft !== null && workflow.error === "draft-changed") {
    importContent = <Alert severity="warning" action={<Button onClick={replaceJson}>Replace JSON</Button>}>
      The organisation changed after this draft was uploaded. Replace the JSON to prepare a fresh comparison.
    </Alert>;
  } else if (draft !== null && (!draft.resolutionsComplete
      || (draftEdit?.kind === "editing" && draftEdit.draftId === draft.id))) {
    importContent = <><OrganisationImportStepper currentStep="colours" />
      {workflow.error === "failure" && <Alert severity="error" action={<Button onClick={() => void workflow.reload()}>
        Reload draft
      </Button>}>The colour choices could not be saved because this draft may have changed. Reload the draft and choose again.</Alert>}
      {generation?.draftId === draft.id && generation.status === "failed" && <GenerationFailure
        onReload={() => void workflow.reload()} onRetry={() => void generatePreview(draft.id)} />}
      <TeamColourResolutionStep busy={workflow.mutation !== "idle"} draft={draft} key={`${draft.id}:${draft.etag}`}
        onContinue={continueWithColours} /></>;
  } else if (draft !== null) {
    importContent = generation?.draftId === draft.id && generation.status === "failed"
      ? <GenerationFailure onReload={() => void workflow.reload()} onRetry={() => void generatePreview(draft.id)} />
      : <Stack direction="row" spacing={2} sx={{ alignItems: "center" }}><CircularProgress size={24} />
        <Typography>Preparing import review…</Typography></Stack>;
  } else if (preview !== undefined && currentStep === "catalogues") {
    importContent = <><OrganisationImportStepper currentStep="catalogues"
      includeConfirm={reviewSteps(preview).includes("confirm")} />
      {preview.stale && !preview.confirmed && <OrganisationImportStaleAlert busy={workflow.mutation !== "idle"}
        onRegenerate={regenerate} />}
      <Button disabled={workflow.mutation !== "idle"} onClick={() => void changeImportSettings()}>Change people policy</Button>
      <OrganisationCatalogueReview busy={workflow.mutation !== "idle"}
        onChangeColourDecisions={() => void changeImportSettings()} onNext={() => remember(preview.id, "people")}
        onReplaceJson={replaceJson} preview={preview} /></>;
  } else if (preview !== undefined && currentStep === "people") {
    importContent = <><OrganisationImportStepper currentStep="people" includeCatalogues={hasCatalogueReview(preview)}
      includeConfirm={reviewSteps(preview).includes("confirm")} />
      {preview.stale && !preview.confirmed && <OrganisationImportStaleAlert busy={workflow.mutation !== "idle"}
        onRegenerate={regenerate} />}
      <Button disabled={workflow.mutation !== "idle"} onClick={() => void changeImportSettings()}>Change people policy</Button>
      <OrganisationPeopleReview busy={workflow.mutation !== "idle"}
        onBack={hasCatalogueReview(preview) ? () => remember(preview.id, "catalogues") : undefined}
        onNext={() => remember(preview.id, "positions")} onReplaceJson={replaceJson} preview={preview} /></>;
  } else if (preview !== undefined && currentStep === "positions") {
    importContent = <><OrganisationImportStepper currentStep="positions" includeCatalogues={hasCatalogueReview(preview)}
      includeConfirm={reviewSteps(preview).includes("confirm")} />
      {preview.stale && !preview.confirmed && <OrganisationImportStaleAlert busy={workflow.mutation !== "idle"}
        onRegenerate={regenerate} />}
      <Button disabled={workflow.mutation !== "idle"} onClick={() => void changeImportSettings()}>Change people policy</Button>
      <OrganisationPositionsReview busy={workflow.mutation !== "idle"} onBack={() => remember(preview.id, "people")}
        onNext={() => remember(preview.id, "confirm")} onReplaceJson={replaceJson} preview={preview} /></>;
  } else if (preview !== undefined && currentStep === "confirm") {
    importContent = <><OrganisationImportStepper currentStep="confirm" includeCatalogues={hasCatalogueReview(preview)} />
      {workflow.error === "failure" && <Alert severity="error">
        {pendingConfirmation !== null
          ? "The confirmation result is uncertain. Retry to use the same confirmation key safely."
          : "The confirmation was rejected. Retry to submit a new attempt with a new confirmation key."}
      </Alert>}
      {preview.stale && !preview.confirmed && <OrganisationImportStaleAlert busy={workflow.mutation !== "idle"}
        onRegenerate={regenerate} />}
      <OrganisationImportConfirm busy={workflow.mutation !== "idle"} onBack={() => remember(preview.id, "positions")}
        onConfirm={confirmImport} preview={preview} /></>;
  } else {
    importContent = <Alert severity="error">The server workflow cannot be shown at this step. Reload it to continue.</Alert>;
  }

  if (recoveryNotice) {
    importContent = <><Alert action={<Button onClick={() => void reloadAfterRecoveryFailure()}>Reload workflow</Button>}
      severity="error">
      The saved confirmation could not be recovered. The current server workflow is shown below.
    </Alert>{importContent}</>;
  }

  return <Stack spacing={3.5}>
    <PageHeader backLabel="Back to Data" backTo="/organisation-data" description="Export portable organisation data or safely prepare a non-destructive JSON merge." title="Organisation data" />
    <EntrySections exporting={exporting} exportError={exportError} importBusy={workflow.mutation !== "idle"}
      onChooseFile={() => setReplacementMode(hasExistingWorkflow)} onExport={() => void download()} />
    <Box aria-label="Current organisation import step" aria-live="polite" component="section" ref={content} role="region">
      <Stack spacing={3}>{importContent}</Stack>
    </Box>
  </Stack>;
}
