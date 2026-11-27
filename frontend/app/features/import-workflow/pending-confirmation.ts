import { isCanonicalUuid, isRecord, isStrongEtag } from "./model";

export type PendingImportConfirmation = {
  previewId: string;
  etag: string;
  idempotencyKey: string;
};

export type PendingConfirmationStore = {
  load: () => PendingImportConfirmation | null;
  save: (value: PendingImportConfirmation) => void;
  clear: () => void;
};

const fields = ["previewId", "etag", "idempotencyKey"] as const;

function decode(value: unknown): PendingImportConfirmation | null {
  if (!isRecord(value)
    || Object.keys(value).length !== fields.length
    || !fields.every((field) => Object.hasOwn(value, field))
    || !isCanonicalUuid(value.previewId)
    || !isStrongEtag(value.etag)
    || !isCanonicalUuid(value.idempotencyKey)) return null;
  return { previewId: value.previewId, etag: value.etag, idempotencyKey: value.idempotencyKey };
}

export function createPendingConfirmationStore(storageKey: string): PendingConfirmationStore {
  return {
    load() {
      const stored = sessionStorage.getItem(storageKey);
      if (stored === null) return null;
      try {
        const pending = decode(JSON.parse(stored) as unknown);
        if (pending !== null) return pending;
      } catch {
        // Corrupt recovery state is never trusted.
      }
      sessionStorage.removeItem(storageKey);
      return null;
    },
    save(value) {
      const pending = decode(value);
      if (pending === null) throw new Error("Invalid pending import confirmation");
      sessionStorage.setItem(storageKey, JSON.stringify(pending));
    },
    clear() {
      sessionStorage.removeItem(storageKey);
    },
  };
}
