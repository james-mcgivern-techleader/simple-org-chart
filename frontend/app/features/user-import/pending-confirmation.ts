import { isStrongEtag } from "./model";

export type PendingImportConfirmation = {
  previewId: string;
  etag: string;
  idempotencyKey: string;
};

const storageKey = "user-import.pending-confirmation";
const uuidPattern = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/;
const fields = ["previewId", "etag", "idempotencyKey"] as const;

function decodePendingImportConfirmation(value: unknown): PendingImportConfirmation | null {
  if (typeof value !== "object" || value === null || Array.isArray(value)) return null;
  const record = value as Record<string, unknown>;
  if (Object.keys(record).length !== fields.length || !fields.every((field) => field in record)) return null;
  if (typeof record.previewId !== "string" || !uuidPattern.test(record.previewId)
    || !isStrongEtag(record.etag)
    || typeof record.idempotencyKey !== "string" || !uuidPattern.test(record.idempotencyKey)) return null;
  return {
    previewId: record.previewId,
    etag: record.etag,
    idempotencyKey: record.idempotencyKey,
  };
}

export function loadPendingImportConfirmation(): PendingImportConfirmation | null {
  const serialized = sessionStorage.getItem(storageKey);
  if (serialized === null) return null;
  try {
    const decoded = decodePendingImportConfirmation(JSON.parse(serialized) as unknown);
    if (decoded) return decoded;
  } catch {
    // Corrupted navigation recovery state is never trusted.
  }
  sessionStorage.removeItem(storageKey);
  return null;
}

export function savePendingImportConfirmation(value: PendingImportConfirmation): void {
  const decoded = decodePendingImportConfirmation(value);
  if (!decoded) throw new Error("Invalid pending import confirmation");
  sessionStorage.setItem(storageKey, JSON.stringify(decoded));
}

export function clearPendingImportConfirmation(): void {
  sessionStorage.removeItem(storageKey);
}
