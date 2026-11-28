import {
  createPendingConfirmationStore,
  type PendingImportConfirmation,
} from "../import-workflow/pending-confirmation";

export type { PendingImportConfirmation };

const store = createPendingConfirmationStore("user-import.pending-confirmation");

export function loadPendingImportConfirmation(): PendingImportConfirmation | null {
  try {
    return store.load();
  } catch {
    return null;
  }
}

export const savePendingImportConfirmation = store.save;
export const clearPendingImportConfirmation = store.clear;
