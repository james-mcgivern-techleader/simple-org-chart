import { decodeOrganisationImportConfirmationResult, type OrganisationImportConfirmationResult } from "./model";
import { isRecord } from "../import-workflow/model";

const key = "organisation-import.confirmation-result";

function decodeStoredResult(value: unknown): OrganisationImportConfirmationResult | null {
  if (!isRecord(value) || Object.keys(value).length !== 10) return null;
  return decodeOrganisationImportConfirmationResult({
    previewId: value.previewId,
    organisationRevision: value.organisationRevision,
    summary: {
      createdPeople: value.createdPeople,
      updatedPeople: value.updatedPeople,
      createdTeams: value.createdTeams,
      recolouredTeams: value.recolouredTeams,
      createdJobRoles: value.createdJobRoles,
      createdPositions: value.createdPositions,
      updatedPositions: value.updatedPositions,
      vacantPositions: value.vacantPositions,
    },
  });
}

export function loadOrganisationImportConfirmationResult(): OrganisationImportConfirmationResult | null {
  const serialized = sessionStorage.getItem(key);
  if (serialized === null) return null;
  try {
    const result = decodeStoredResult(JSON.parse(serialized) as unknown);
    if (result !== null) return result;
  } catch {
    // Corrupt recovery state is never trusted.
  }
  sessionStorage.removeItem(key);
  return null;
}

export function saveOrganisationImportConfirmationResult(result: OrganisationImportConfirmationResult): void {
  const safe = decodeStoredResult(result);
  if (safe === null) throw new Error("Invalid organisation import confirmation result");
  sessionStorage.setItem(key, JSON.stringify(safe));
}

export function clearOrganisationImportConfirmationResult(): void {
  sessionStorage.removeItem(key);
}
