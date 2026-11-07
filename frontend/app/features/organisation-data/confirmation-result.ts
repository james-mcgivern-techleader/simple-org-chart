import { decodeOrganisationImportConfirmationResult, type OrganisationImportConfirmationResult } from "./model";

const key = "organisation-import.confirmation-result";

export function loadOrganisationImportConfirmationResult(): OrganisationImportConfirmationResult | null {
  const serialized = sessionStorage.getItem(key);
  if (serialized === null) return null;
  try {
    const result = decodeOrganisationImportConfirmationResult(JSON.parse(serialized) as unknown);
    if (result !== null) return result;
  } catch {
    // Corrupt recovery state is never trusted.
  }
  sessionStorage.removeItem(key);
  return null;
}

export function saveOrganisationImportConfirmationResult(result: OrganisationImportConfirmationResult): void {
  const safe = decodeOrganisationImportConfirmationResult(result);
  if (safe === null) throw new Error("Invalid organisation import confirmation result");
  sessionStorage.setItem(key, JSON.stringify(safe));
}

export function clearOrganisationImportConfirmationResult(): void {
  sessionStorage.removeItem(key);
}
