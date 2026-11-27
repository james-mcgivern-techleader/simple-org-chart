import type {
  OrganisationImportCatalogueRow,
  OrganisationImportConfirmationResponse,
  OrganisationImportDraftResponse,
  OrganisationImportIssue as ImportIssue,
  OrganisationImportPersonRow,
  OrganisationImportPositionRow,
  OrganisationImportPreviewResponse,
  TeamColourDecision as ColourDecision,
} from "../../api/generated/types.gen";
import type { Etagged, ImportWorkflow } from "../import-workflow/model";

export type {
  OrganisationImportCatalogueRow as CatalogueRow,
  OrganisationImportIssue,
  OrganisationImportPersonRow as PersonRow,
  OrganisationImportPositionRow as PositionRow,
  OrganisationImportPositionValues as PositionValues,
  TeamColourConflict,
  TeamColourDecision,
} from "../../api/generated/types.gen";
export { isStrongEtag } from "../import-workflow/model";

export type OrganisationExistingEmailStrategy = OrganisationImportDraftResponse["existingEmailStrategy"];
export type TeamColourResolution = ColourDecision["resolution"];
export type OrganisationImportIssueCode = ImportIssue["code"];
export type CatalogueAction = OrganisationImportCatalogueRow["action"];
export type OrganisationPersonAction = OrganisationImportPersonRow["action"];
export type OverwriteField = OrganisationImportPersonRow["overwriteFields"][number];
export type OrganisationPositionAction = OrganisationImportPositionRow["action"];
export type OrganisationImportDraftPayload = OrganisationImportDraftResponse;
export type OrganisationImportPreviewPayload = OrganisationImportPreviewResponse;
export type OrganisationImportDraft = Etagged<OrganisationImportDraftPayload>;
export type OrganisationImportPreview = Etagged<OrganisationImportPreviewPayload>;
export type OrganisationImportWorkflow = ImportWorkflow<OrganisationImportDraftPayload, OrganisationImportPreviewPayload>;
export type OrganisationImportConfirmationResult = Pick<OrganisationImportConfirmationResponse, "previewId" | "organisationRevision">
  & OrganisationImportConfirmationResponse["summary"];

export function toOrganisationImportConfirmationResult(receipt: OrganisationImportConfirmationResponse): OrganisationImportConfirmationResult {
  return { previewId: receipt.previewId, organisationRevision: receipt.organisationRevision, ...receipt.summary };
}
