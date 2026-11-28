import { zConfirmUserImportPreviewPath } from "../../api/generated/zod.gen";
import { parseApiResponse } from "../../api/parse-response";
import type { UserImportReviewStep } from "./import-review-steps";

const storageKey = "user-import.navigation";
const steps: UserImportReviewStep[] = ["teams", "jobRoles", "users", "confirm"];

type StoredNavigation = { previewId: string; step: UserImportReviewStep };

function decode(value: unknown): StoredNavigation | null {
  if (typeof value !== "object" || value === null || Array.isArray(value)) return null;
  const record = value as Record<string, unknown>;
  const path = parseApiResponse(zConfirmUserImportPreviewPath, record);
  if (
    path === null ||
    Object.keys(record).length !== 2 ||
    typeof record.step !== "string" ||
    !steps.includes(record.step as UserImportReviewStep)
  )
    return null;
  return { previewId: path.previewId, step: record.step as UserImportReviewStep };
}

function removeStoredNavigation(): void {
  try {
    sessionStorage.removeItem(storageKey);
  } catch {
    // Navigation cleanup must not hide authoritative workflow state.
  }
}

export function loadImportNavigationStep(previewId: string): UserImportReviewStep | null {
  try {
    const serialized = sessionStorage.getItem(storageKey);
    if (serialized === null) return null;
    const stored = decode(JSON.parse(serialized) as unknown);
    if (stored?.previewId === previewId) return stored.step;
  } catch {
    // Unavailable or corrupted convenience state never influences server state.
  }
  removeStoredNavigation();
  return null;
}

export function saveImportNavigationStep(previewId: string, step: UserImportReviewStep): void {
  const stored = decode({ previewId, step });
  if (!stored) throw new Error("Invalid user import navigation state");
  try {
    sessionStorage.setItem(storageKey, JSON.stringify(stored));
  } catch {
    // Navigation remains usable when convenience storage is unavailable.
  }
}

export function clearImportNavigationState(): void {
  removeStoredNavigation();
}
