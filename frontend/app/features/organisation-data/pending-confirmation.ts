import { isStrongEtag } from "./model";

export type PendingOrganisationImportConfirmation = { previewId: string; etag: string; idempotencyKey: string };
const key = "organisation-import.pending-confirmation";
const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/;
const fields = ["previewId", "etag", "idempotencyKey"] as const;
function decode(value: unknown): PendingOrganisationImportConfirmation | null {
  if (typeof value !== "object" || value === null || Array.isArray(value)) return null;
  const record = value as Record<string, unknown>;
  return Object.keys(record).length === fields.length && fields.every((field) => field in record) && typeof record.previewId === "string" && uuid.test(record.previewId) && isStrongEtag(record.etag) && typeof record.idempotencyKey === "string" && uuid.test(record.idempotencyKey) ? { previewId: record.previewId, etag: record.etag, idempotencyKey: record.idempotencyKey } : null;
}
export function loadPendingOrganisationImportConfirmation(): PendingOrganisationImportConfirmation | null { const stored = sessionStorage.getItem(key); if (stored === null) return null; try { const pending = decode(JSON.parse(stored) as unknown); if (pending) return pending; } catch { /* Corrupt recovery state is never trusted. */ } sessionStorage.removeItem(key); return null; }
export function savePendingOrganisationImportConfirmation(value: PendingOrganisationImportConfirmation): void { const pending = decode(value); if (!pending) throw new Error("Invalid pending organisation import confirmation"); sessionStorage.setItem(key, JSON.stringify(pending)); }
export function clearPendingOrganisationImportConfirmation(): void { sessionStorage.removeItem(key); }
