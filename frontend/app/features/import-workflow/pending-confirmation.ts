import {
  zConfirmUserImportPreviewPath,
  zImportIdempotencyKey,
  zStrongEtag,
} from "../../api/generated/zod.gen";
import { parseApiResponse } from "../../api/parse-response";
import { isRecord } from "./model";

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
  if (!isRecord(value)) return null;
  const path = parseApiResponse(zConfirmUserImportPreviewPath, value);
  const etag = parseApiResponse(zStrongEtag, value.etag);
  const idempotencyKey = parseApiResponse(zImportIdempotencyKey, value.idempotencyKey);
  if (
    path === null ||
    etag === null ||
    idempotencyKey === null ||
    Object.keys(value).length !== fields.length ||
    !fields.every((field) => Object.hasOwn(value, field))
  )
    return null;
  return { previewId: path.previewId, etag, idempotencyKey };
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
