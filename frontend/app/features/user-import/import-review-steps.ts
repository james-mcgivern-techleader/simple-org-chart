import type { UserImportPreview } from "./model";

export type UserImportReviewStep = "teams" | "jobRoles" | "users" | "confirm";

export function reviewSteps(preview: UserImportPreview): UserImportReviewStep[] {
  const steps: UserImportReviewStep[] = [];
  if (preview.newTeams.length > 0) steps.push("teams");
  if (preview.newJobRoles.length > 0) steps.push("jobRoles");
  steps.push("users");
  if (!preview.confirmed && (preview.confirmable || (preview.valid && preview.stale))) {
    steps.push("confirm");
  }
  return steps;
}

export function firstReviewStep(
  preview: UserImportPreview,
): Exclude<UserImportReviewStep, "confirm"> {
  return reviewSteps(preview)[0] as Exclude<UserImportReviewStep, "confirm">;
}

export function clampReviewStep(
  preview: UserImportPreview,
  requested: UserImportReviewStep | null,
): UserImportReviewStep {
  const permitted = reviewSteps(preview);
  return requested !== null && permitted.includes(requested)
    ? requested
    : firstReviewStep(preview);
}
