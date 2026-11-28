import { Box, Button, Stack } from "@mui/material";
import { useEffect, useEffectEvent, useRef, useState, type ReactElement } from "react";

import { ImportJobRolesStep } from "./import-job-roles-step";
import { ImportStepper } from "./import-stepper";
import { firstReviewStep, reviewSteps, type UserImportReviewStep } from "./import-review-steps";
import { ImportTeamsStep } from "./import-teams-step";
import { ImportUsersStep } from "./import-users-step";
import type { UserImportPreview } from "./model";

type ReviewPageStep = Exclude<UserImportReviewStep, "confirm">;

export type UserImportReviewProps = {
  preview: UserImportPreview;
  initialStep: ReviewPageStep | null;
  busy: boolean;
  onBackToMap: () => Promise<boolean>;
  onReplaceCsv: () => void;
  onReachConfirm: () => void;
  onStepChange: (step: ReviewPageStep) => void;
};

type Navigation = { previewId: string; step: ReviewPageStep };

function reviewPageSteps(preview: UserImportPreview): ReviewPageStep[] {
  return reviewSteps(preview).filter((step): step is ReviewPageStep => step !== "confirm");
}

export function UserImportReview({
  preview,
  initialStep,
  busy,
  onBackToMap,
  onReplaceCsv,
  onReachConfirm,
  onStepChange,
}: UserImportReviewProps): ReactElement {
  const initial =
    initialStep !== null && reviewPageSteps(preview).includes(initialStep)
      ? initialStep
      : firstReviewStep(preview);
  const [navigation, setNavigation] = useState<Navigation>({
    previewId: preview.id,
    step: initial,
  });
  const [issueFocusKey, setIssueFocusKey] = useState(0);
  const [pendingPreviewId, setPendingPreviewId] = useState<string | null>(null);
  const mounted = useRef(true);
  const content = useRef<HTMLDivElement>(null);
  const reportStepChange = useEffectEvent(onStepChange);

  const permitted = reviewPageSteps(preview);
  const requested = navigation.previewId === preview.id ? navigation.step : initialStep;
  const currentStep =
    requested !== null && permitted.includes(requested) ? requested : firstReviewStep(preview);
  const currentIndex = permitted.indexOf(currentStep);
  const actionPending = pendingPreviewId === preview.id;
  const disabled = busy || actionPending;
  const confirmAvailable = reviewSteps(preview).includes("confirm");

  useEffect(
    () => () => {
      mounted.current = false;
    },
    [],
  );

  useEffect(() => {
    reportStepChange(currentStep);
  }, [currentStep, preview.id]);

  useEffect(() => {
    content.current?.querySelector<HTMLElement>("h2")?.focus();
  }, [currentStep, preview.id]);

  function goTo(step: ReviewPageStep): void {
    setNavigation({ previewId: preview.id, step });
  }

  function next(): void {
    const nextStep = permitted[currentIndex + 1];
    if (nextStep) {
      goTo(nextStep);
    } else if (confirmAvailable) {
      onReachConfirm();
    } else {
      setIssueFocusKey((current) => current + 1);
    }
  }

  async function backToMap(): Promise<void> {
    if (busy || actionPending) return;
    setPendingPreviewId(preview.id);
    try {
      await onBackToMap();
    } catch {
      // The workflow/page composer owns transition error presentation.
    } finally {
      if (mounted.current) setPendingPreviewId(null);
    }
  }

  function replaceCsv(): void {
    if (busy || actionPending) return;
    setPendingPreviewId(preview.id);
    try {
      onReplaceCsv();
    } catch (error) {
      setPendingPreviewId(null);
      throw error;
    }
  }

  let review: ReactElement;
  switch (currentStep) {
    case "teams":
      review = <ImportTeamsStep overallValid={preview.valid} teams={preview.newTeams} />;
      break;
    case "jobRoles":
      review = <ImportJobRolesStep jobRoles={preview.newJobRoles} overallValid={preview.valid} />;
      break;
    case "users":
      review = <ImportUsersStep issueFocusKey={issueFocusKey} key={preview.id} preview={preview} />;
      break;
  }

  return (
    <Stack spacing={3}>
      <ImportStepper
        confirmAvailable={confirmAvailable}
        currentStep={currentStep}
        includeJobRoles={preview.newJobRoles.length > 0}
        includeTeams={preview.newTeams.length > 0}
      />
      <Box ref={content}>{review}</Box>
      <Stack direction="row" spacing={1.5} sx={{ flexWrap: "wrap" }}>
        <Button
          disabled={disabled || currentIndex === 0}
          onClick={() => goTo(permitted[currentIndex - 1])}
        >
          Back
        </Button>
        <Button disabled={disabled} onClick={next} variant="contained">
          Next
        </Button>
        <Button disabled={disabled} onClick={() => void backToMap()}>
          Back to Map
        </Button>
        <Button disabled={disabled} onClick={replaceCsv}>
          Replace CSV
        </Button>
      </Stack>
    </Stack>
  );
}
