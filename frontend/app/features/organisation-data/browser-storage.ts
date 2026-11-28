import {
  zOrganisationImportPreviewResponse,
  zOrganisationImportPreviewSummary,
} from "../../api/generated/zod.gen";
import { parseApiResponse } from "../../api/parse-response";
import type { OrganisationImportPreview } from "./model";

export type ReviewStep = "catalogues" | "people" | "positions" | "confirm";
export type Navigation = { previewId: string; step: ReviewStep };
type ConfirmationSummary = { previewId: OrganisationImportPreview["id"] } & Pick<
  OrganisationImportPreview["summary"],
  "noChangePeople" | "skippedPeople"
>;

const navigationKey = "organisation-import.navigation";
const confirmationSummaryKey = "organisation-import.confirmation-summary";
const reviewStepValues: ReviewStep[] = ["catalogues", "people", "positions", "confirm"];
const confirmationSummarySchema = zOrganisationImportPreviewSummary
  .pick({ noChangePeople: true, skippedPeople: true })
  .extend({ previewId: zOrganisationImportPreviewResponse.shape.id });

function record(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

export function loadNavigation(previewId: string): ReviewStep | null {
  const serialized = sessionStorage.getItem(navigationKey);
  if (serialized === null) return null;
  try {
    const value: unknown = JSON.parse(serialized);
    if (
      record(value) &&
      Object.keys(value).length === 2 &&
      value.previewId === previewId &&
      typeof value.step === "string" &&
      reviewStepValues.includes(value.step as ReviewStep)
    ) {
      return value.step as ReviewStep;
    }
  } catch {
    // Convenience navigation is discarded when it cannot be trusted.
  }
  sessionStorage.removeItem(navigationKey);
  return null;
}

export function saveNavigation(previewId: string, step: ReviewStep): void {
  sessionStorage.setItem(navigationKey, JSON.stringify({ previewId, step } satisfies Navigation));
}

export function clearNavigation(): void {
  sessionStorage.removeItem(navigationKey);
}

export function saveConfirmationSummary(preview: OrganisationImportPreview): void {
  const value: ConfirmationSummary = {
    previewId: preview.id,
    noChangePeople: preview.summary.noChangePeople,
    skippedPeople: preview.summary.skippedPeople,
  };
  sessionStorage.setItem(confirmationSummaryKey, JSON.stringify(value));
}

export function loadConfirmationSummary(previewId: string): ConfirmationSummary | null {
  const serialized = sessionStorage.getItem(confirmationSummaryKey);
  if (serialized === null) return null;
  try {
    const value: unknown = JSON.parse(serialized);
    const summary = parseApiResponse(confirmationSummarySchema, value);
    // Stored preview fields must belong to this receipt and contain no unrelated data.
    if (
      summary !== null &&
      summary.previewId === previewId &&
      record(value) &&
      Object.keys(value).length === Object.keys(summary).length
    ) {
      return summary;
    }
  } catch {
    // Corrupt presentation-only recovery state is discarded.
  }
  sessionStorage.removeItem(confirmationSummaryKey);
  return null;
}

export function clearConfirmationSummary(): void {
  sessionStorage.removeItem(confirmationSummaryKey);
}
