import {
  createPendingConfirmationStore,
  type PendingImportConfirmation,
} from "../import-workflow/pending-confirmation";

export type PendingOrganisationImportConfirmation = PendingImportConfirmation;

const store = createPendingConfirmationStore("organisation-import.pending-confirmation");

export const loadPendingOrganisationImportConfirmation = store.load;
export const savePendingOrganisationImportConfirmation = store.save;
export const clearPendingOrganisationImportConfirmation = store.clear;
