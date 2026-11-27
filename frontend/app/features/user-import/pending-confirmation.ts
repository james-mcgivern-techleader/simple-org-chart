import {
  createPendingConfirmationStore,
  type PendingImportConfirmation,
} from "../import-workflow/pending-confirmation";

export type { PendingImportConfirmation };

const store = createPendingConfirmationStore("user-import.pending-confirmation");

export const loadPendingImportConfirmation = store.load;
export const savePendingImportConfirmation = store.save;
export const clearPendingImportConfirmation = store.clear;
