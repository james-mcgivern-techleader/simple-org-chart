import { Alert, Box, Button, CircularProgress, Stack, Typography } from "@mui/material";
import { useEffect, useRef, useState, type ReactElement } from "react";

import { PageHeader } from "../../components/page-header";
import { ImportConfirmStep } from "./import-confirm-step";
import {
  clearImportNavigationState,
  loadImportNavigationStep,
  saveImportNavigationStep,
} from "./import-navigation-state";
import {
  clampReviewStep,
  firstReviewStep,
  reviewSteps,
  type UserImportReviewStep,
} from "./import-review-steps";
import { ImportStaleAlert } from "./import-stale-alert";
import { ImportStepper } from "./import-stepper";
import { ImportSummaryStep } from "./import-summary-step";
import { loadPendingImportConfirmation } from "./pending-confirmation";
import type { UserImportConfirmationResult, UserImportPreview } from "./model";
import { UserImportReview } from "./user-import-review";
import { UserImportSetup } from "./user-import-setup";
import { useUserImportWorkflow } from "./use-user-import-workflow";

type Navigation = { previewId: string; step: UserImportReviewStep };

function resultFromConfirmedPreview(preview: UserImportPreview): UserImportConfirmationResult {
  return {
    previewId: preview.id,
    createdUsers: preview.summary.createRows,
    updatedUsers: preview.summary.overwriteRows,
    createdJobRoles: preview.summary.newJobRoles,
    createdTeams: preview.summary.newTeams,
    organisationRevision:
      preview.currentOrganisationRevision ?? preview.capturedOrganisationRevision ?? 0,
  };
}

// eslint-disable-next-line max-lines-per-function, complexity -- legacy complexity debt
export function UserImportPage(): ReactElement {
  const workflow = useUserImportWorkflow();
  const [replacementMode, setReplacementMode] = useState(false);
  const [navigation, setNavigation] = useState<Navigation | null>(null);
  const [recovering, setRecovering] = useState(false);
  const [recoveryFailed, setRecoveryFailed] = useState(false);
  const [recoveryStarted, setRecoveryStarted] = useState(false);
  const recoveryAttempted = useRef(false);
  const content = useRef<HTMLDivElement>(null);
  const preview = workflow.state.status === "preview" ? workflow.state.preview : undefined;
  const pendingConfirmation =
    workflow.state.status === "empty" ? loadPendingImportConfirmation() : null;
  const pendingConfirmationKey =
    pendingConfirmation === null
      ? null
      : `${pendingConfirmation.previewId}:${pendingConfirmation.etag}:${pendingConfirmation.idempotencyKey}`;
  const replayPendingConfirmation = workflow.replayPendingConfirmation;
  const workflowStatus = workflow.state.status;
  const requestedStep = preview
    ? navigation?.previewId === preview.id
      ? navigation.step
      : loadImportNavigationStep(preview.id)
    : null;
  const currentStep =
    preview && !preview.confirmed && workflow.confirmationResult === null
      ? clampReviewStep(preview, requestedStep)
      : null;
  const focusIdentity = replacementMode
    ? "replacement"
    : workflow.confirmationResult
      ? "summary-result"
      : preview?.confirmed
        ? `summary:${preview.id}`
        : preview
          ? `${preview.id}:${currentStep}`
          : workflow.state.status;

  useEffect(() => {
    const heading = content.current?.querySelector<HTMLElement>("h2");
    if (heading) {
      heading.setAttribute("tabindex", "-1");
      heading.focus();
    }
  }, [focusIdentity]);

  useEffect(() => {
    if (workflow.confirmationResult !== null || preview?.confirmed) clearImportNavigationState();
  }, [preview?.confirmed, workflow.confirmationResult]);

  useEffect(() => {
    if (workflowStatus !== "empty" || pendingConfirmationKey === null || recoveryAttempted.current)
      return;
    recoveryAttempted.current = true;
    let cancelled = false;
    void Promise.resolve().then(async () => {
      if (cancelled) return;
      setRecoveryStarted(true);
      setRecovering(true);
      setRecoveryFailed(false);
      try {
        const replayed = await replayPendingConfirmation();
        if (!cancelled) setRecoveryFailed(!replayed);
      } catch {
        if (!cancelled) setRecoveryFailed(true);
      } finally {
        if (!cancelled) setRecovering(false);
      }
    });
    return () => {
      cancelled = true;
    };
  }, [pendingConfirmationKey, replayPendingConfirmation, workflowStatus]);

  function remember(previewId: string, step: UserImportReviewStep): void {
    saveImportNavigationStep(previewId, step);
    setNavigation({ previewId, step });
  }

  function acceptPreview(next: UserImportPreview): void {
    clearImportNavigationState();
    const first = firstReviewStep(next);
    remember(next.id, first);
    setReplacementMode(false);
  }

  async function backToMap(): Promise<boolean> {
    const returned = await workflow.returnToMap();
    if (returned) {
      clearImportNavigationState();
      setNavigation(null);
    }
    return returned;
  }

  function replaceCsv(): void {
    clearImportNavigationState();
    setNavigation(null);
    setReplacementMode(true);
  }

  async function regenerate(): Promise<boolean> {
    const regenerated = await workflow.revalidate();
    if (!regenerated || regenerated.id === preview?.id) return false;
    acceptPreview(regenerated);
    return true;
  }

  async function retryRecovery(): Promise<void> {
    if (recovering) return;
    setRecovering(true);
    setRecoveryFailed(false);
    try {
      const replayed = await workflow.replayPendingConfirmation();
      setRecoveryFailed(!replayed);
    } catch {
      setRecoveryFailed(true);
    } finally {
      setRecovering(false);
    }
  }

  let stepContent: ReactElement;
  if (replacementMode) {
    stepContent = (
      <>
        <ImportStepper
          confirmAvailable
          currentStep="upload"
          includeJobRoles={false}
          includeTeams={false}
        />
        <UserImportSetup
          onCancelReplacement={() => setReplacementMode(false)}
          onPreview={acceptPreview}
          onRequestReplace={replaceCsv}
          replacementMode
          workflow={workflow}
        />
      </>
    );
  } else if (workflow.confirmationResult) {
    stepContent = (
      <>
        <ImportStepper
          confirmAvailable
          currentStep="summary"
          includeJobRoles={Boolean(preview?.newJobRoles.length)}
          includeTeams={Boolean(preview?.newTeams.length)}
        />
        <ImportSummaryStep
          onImportAnother={replaceCsv}
          preview={preview}
          result={workflow.confirmationResult}
        />
      </>
    );
  } else if (preview?.confirmed) {
    stepContent = (
      <>
        <ImportStepper
          confirmAvailable
          currentStep="summary"
          includeJobRoles={preview.newJobRoles.length > 0}
          includeTeams={preview.newTeams.length > 0}
        />
        <ImportSummaryStep
          onImportAnother={replaceCsv}
          preview={preview}
          result={resultFromConfirmedPreview(preview)}
        />
      </>
    );
  } else if (workflow.state.status === "empty" && pendingConfirmation !== null) {
    stepContent =
      recovering || !recoveryStarted ? (
        <Stack direction="row" spacing={2} sx={{ alignItems: "center" }}>
          <CircularProgress size={24} />
          <Typography>Recovering import confirmation…</Typography>
        </Stack>
      ) : (
        <Alert
          severity="error"
          action={
            <Button disabled={recovering} onClick={() => void retryRecovery()}>
              Retry confirmation
            </Button>
          }
        >
          {recoveryFailed
            ? "We couldn’t determine whether the import completed. Retry safely with the same confirmation key."
            : "Recovering the import confirmation."}
        </Alert>
      );
  } else if (preview && currentStep === "confirm") {
    const confirmAvailable = reviewSteps(preview).includes("confirm");
    stepContent = (
      <>
        <ImportStepper
          confirmAvailable={confirmAvailable}
          currentStep="confirm"
          includeJobRoles={preview.newJobRoles.length > 0}
          includeTeams={preview.newTeams.length > 0}
        />
        {workflow.error === "failure" && (
          <Alert severity="error">
            The confirmation result is uncertain. Retry to use the same confirmation key safely.
          </Alert>
        )}
        {preview.stale ? (
          <ImportStaleAlert busy={workflow.mutation !== "idle"} onRegenerate={regenerate} />
        ) : (
          <ImportConfirmStep
            busy={workflow.mutation !== "idle"}
            onBack={() => remember(preview.id, "users")}
            onConfirm={() => void workflow.confirm()}
            preview={preview}
          />
        )}
      </>
    );
  } else if (preview && currentStep !== null) {
    stepContent = (
      <UserImportReview
        busy={workflow.mutation !== "idle"}
        initialStep={currentStep === "confirm" ? null : currentStep}
        onBackToMap={backToMap}
        onReachConfirm={() => remember(preview.id, "confirm")}
        onReplaceCsv={replaceCsv}
        onStepChange={(step) => remember(preview.id, step)}
        preview={preview}
      />
    );
  } else {
    const setupStep = workflow.state.status === "draft" && !replacementMode ? "map" : "upload";
    stepContent = (
      <>
        {workflow.state.status !== "loading" && workflow.state.status !== "error" && (
          <ImportStepper
            confirmAvailable
            currentStep={setupStep}
            includeJobRoles={false}
            includeTeams={false}
          />
        )}
        <UserImportSetup
          onCancelReplacement={() => setReplacementMode(false)}
          onPreview={acceptPreview}
          onRequestReplace={replaceCsv}
          replacementMode={replacementMode}
          workflow={workflow}
        />
      </>
    );
  }

  return (
    <Stack spacing={3.5}>
      <PageHeader
        backLabel="Back to Data"
        backTo="/organisation-data"
        description="Upload, review, and atomically import users and any missing catalogues."
        title="Import users from CSV"
      />
      <Box aria-label="Current import step" aria-live="polite" ref={content} role="region">
        <Stack spacing={3}>{stepContent}</Stack>
      </Box>
    </Stack>
  );
}
