import { zConfirmOrganisationImportPreviewResponse } from "../../api/generated/zod.gen";
import { parseApiResponse } from "../../api/parse-response";
import { isRecord } from "../import-workflow/model";
import {
  toOrganisationImportConfirmationResult,
  type OrganisationImportConfirmationResult,
} from "./model";

const key = "organisation-import.confirmation-result";

function decodeStoredResult(value: unknown): OrganisationImportConfirmationResult | null {
  if (!isRecord(value)) return null;
  // Storage keeps the flattened presentation result; validate its wire shape first.
  const { previewId, organisationRevision, ...summary } = value;
  const receipt = parseApiResponse(zConfirmOrganisationImportPreviewResponse, {
    previewId,
    organisationRevision,
    summary,
  });
  if (receipt === null) return null;
  const result = toOrganisationImportConfirmationResult(receipt);
  // This browser-owned record must contain only receipt fields.
  return Object.keys(value).length === Object.keys(result).length ? result : null;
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

export function saveOrganisationImportConfirmationResult(
  result: OrganisationImportConfirmationResult,
): void {
  const safe = decodeStoredResult(result);
  if (safe === null) throw new Error("Invalid organisation import confirmation result");
  sessionStorage.setItem(key, JSON.stringify(safe));
}

export function clearOrganisationImportConfirmationResult(): void {
  sessionStorage.removeItem(key);
}
