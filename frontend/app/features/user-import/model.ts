import type {
  UserImportConfirmationResponse,
  UserImportDraftResponse,
  UserImportDraftSettings as DraftSettings,
  UserImportIssue as ImportIssue,
  UserImportPreviewResponse,
  UserImportPreviewRow,
} from "../../api/generated/types.gen";
import type { Etagged, ImportWorkflow } from "../import-workflow/model";

export type { UserImportMappings, UserImportPreviewRow } from "../../api/generated/types.gen";
export type FirstRow = UserImportDraftResponse["firstRow"];
export type ExistingEmailStrategy = DraftSettings["existingEmailStrategy"];
export type UserImportField = NonNullable<ImportIssue["field"]>;
export type UserImportIssue = ImportIssue;
export type UserImportColumn = UserImportDraftResponse["columns"][number];
export type UserImportOverwriteField = UserImportPreviewRow["overwriteFields"][number];
export type UserImportDraftSettings = DraftSettings;
export type UserImportDraftPayload = UserImportDraftResponse;
export type UserImportPreviewPayload = UserImportPreviewResponse;
export type UserImportDraft = Etagged<UserImportDraftPayload>;
export type UserImportPreview = Etagged<UserImportPreviewPayload>;
export type UserImportWorkflow = ImportWorkflow<UserImportDraftPayload, UserImportPreviewPayload>;
export type UserImportConfirmationResult = Pick<
  UserImportConfirmationResponse,
  "previewId" | "organisationRevision"
> &
  UserImportConfirmationResponse["summary"];

export function toUserImportConfirmationResult(
  receipt: UserImportConfirmationResponse,
): UserImportConfirmationResult {
  return {
    previewId: receipt.previewId,
    organisationRevision: receipt.organisationRevision,
    ...receipt.summary,
  };
}
