import type { z } from "zod";

import type {
  UserImportDraftCreateRequest,
  UserImportDraftSettingsRequest,
  UserImportWorkflowResponse,
} from "../../api/generated/types.gen";
import {
  zConfirmUserImportPreviewResponse,
  zCreateUserImportDraftResponse,
  zCreateUserImportPreviewResponse,
  zGetUserImportWorkflowResponse,
  zReturnUserImportPreviewToDraftResponse,
  zRevalidateUserImportPreviewResponse,
  zUpdateUserImportDraftResponse,
  zUserImportApiError,
} from "../../api/generated/zod.gen";
import type { ApiRequest } from "../../auth/session";
import type {
  ConfirmImportResult,
  ImportMutationFailure as SharedImportMutationFailure,
  ImportRequestPassthrough,
} from "../import-workflow/model";
import {
  classifyImportMutationFailure,
  parseImportError,
  attachWorkflowEtag,
  parseWorkflowResponse,
  importRequestPassthrough,
  readImportJson,
  requestImportConfirmation,
} from "../import-workflow/protocol";
import {
  toUserImportConfirmationResult,
  type ExistingEmailStrategy,
  type FirstRow,
  type UserImportConfirmationResult,
  type UserImportDraft,
  type UserImportDraftSettings,
  type UserImportIssue,
  type UserImportPreview,
  type UserImportWorkflow,
} from "./model";

type RequestPassthrough = ImportRequestPassthrough;
export type ImportMutationFailure = SharedImportMutationFailure;
export type LoadImportWorkflowResult =
  { status: "success"; workflow: UserImportWorkflow } | RequestPassthrough | { status: "failure" };
export type CreateImportDraftResult =
  | { status: "success"; draft: UserImportDraft }
  | { status: "upload-rejected"; issues: UserImportIssue[] }
  | ImportMutationFailure;
export type UpdateImportDraftResult =
  { status: "success"; draft: UserImportDraft } | ImportMutationFailure;
export type GenerateImportPreviewResult =
  | { status: "success"; preview: UserImportPreview }
  | { status: "mapping-rejected"; draft: UserImportDraft }
  | ImportMutationFailure;
export type ReturnPreviewToDraftResult =
  { status: "success"; draft: UserImportDraft } | ImportMutationFailure;
export type RevalidateImportPreviewResult =
  { status: "success"; preview: UserImportPreview } | ImportMutationFailure;
export type ConfirmImportPreviewResult = ConfirmImportResult<UserImportConfirmationResult>;
export type ImportInheritance = { kind: "draft" | "preview"; id: string };

async function workflow(
  response: Response,
  schema: z.ZodType<UserImportWorkflowResponse>,
): Promise<UserImportWorkflow | null> {
  return parseWorkflowResponse(response, schema);
}

async function draft(
  response: Response,
  status: number,
  schema: z.ZodType<UserImportWorkflowResponse>,
): Promise<UserImportDraft | null> {
  if (response.status !== status) return null;
  const decoded = await workflow(response, schema);
  return decoded?.kind === "draft" ? decoded.draft : null;
}

async function preview(
  response: Response,
  status: number,
  schema: z.ZodType<UserImportWorkflowResponse>,
): Promise<UserImportPreview | null> {
  if (response.status !== status) return null;
  const decoded = await workflow(response, schema);
  return decoded?.kind === "preview" ? decoded.preview : null;
}

export async function loadImportWorkflow(request: ApiRequest): Promise<LoadImportWorkflowResult> {
  try {
    const result = await request("/api/imports/users/workflow", {
      method: "GET",
      headers: { Accept: "application/json" },
    });
    const auth = importRequestPassthrough(result);
    if (auth) return auth;
    if (result.kind !== "success" || result.response.status !== 200) return { status: "failure" };
    const decoded = await workflow(result.response, zGetUserImportWorkflowResponse);
    return decoded ? { status: "success", workflow: decoded } : { status: "failure" };
  } catch {
    return { status: "failure" };
  }
}

export async function createImportDraft(
  request: ApiRequest,
  file: File,
  firstRow: FirstRow,
  inheritFrom?: ImportInheritance,
): Promise<CreateImportDraftResult> {
  const settings: UserImportDraftCreateRequest = { firstRow };
  if (inheritFrom?.kind === "draft") settings.inheritFromDraftId = inheritFrom.id;
  if (inheritFrom?.kind === "preview") settings.inheritFromPreviewId = inheritFrom.id;
  const form = new FormData();
  form.append("file", file);
  form.append("settings", new Blob([JSON.stringify(settings)], { type: "application/json" }));
  try {
    const result = await request("/api/imports/users/drafts", {
      method: "POST",
      headers: { Accept: "application/json" },
      body: form,
    });
    const auth = importRequestPassthrough(result);
    if (auth) return auth;
    if (result.kind !== "success") return { status: "indeterminate" };
    if (result.response.status === 201) {
      const decoded = await draft(result.response, 201, zCreateUserImportDraftResponse);
      return decoded ? { status: "success", draft: decoded } : { status: "indeterminate" };
    }
    if (result.response.status === 422) {
      const error = parseImportError(
        zUserImportApiError,
        await readImportJson(result.response),
        422,
      );
      return error?.code === "IMPORT_DRAFT_INVALID" && error.issues !== undefined
        ? { status: "upload-rejected", issues: error.issues }
        : { status: "indeterminate" };
    }
    return classifyImportMutationFailure(result.response, zUserImportApiError);
  } catch {
    return { status: "indeterminate" };
  }
}

export async function updateImportDraftSettings(
  request: ApiRequest,
  draftId: string,
  etag: string,
  settings: UserImportDraftSettings,
): Promise<UpdateImportDraftResult> {
  try {
    const result = await request(`/api/imports/users/drafts/${encodeURIComponent(draftId)}`, {
      method: "PUT",
      headers: { Accept: "application/json", "Content-Type": "application/json", "If-Match": etag },
      body: JSON.stringify(settings satisfies UserImportDraftSettingsRequest),
    });
    const auth = importRequestPassthrough(result);
    if (auth) return auth;
    if (result.kind !== "success") return { status: "indeterminate" };
    if (result.response.status === 200) {
      const decoded = await draft(result.response, 200, zUpdateUserImportDraftResponse);
      return decoded ? { status: "success", draft: decoded } : { status: "indeterminate" };
    }
    return classifyImportMutationFailure(result.response, zUserImportApiError);
  } catch {
    return { status: "indeterminate" };
  }
}

export async function generateImportPreview(
  request: ApiRequest,
  draftId: string,
  etag: string,
): Promise<GenerateImportPreviewResult> {
  try {
    const result = await request(
      `/api/imports/users/drafts/${encodeURIComponent(draftId)}/previews`,
      {
        method: "POST",
        headers: { Accept: "application/json", "If-Match": etag },
      },
    );
    const auth = importRequestPassthrough(result);
    if (auth) return auth;
    if (result.kind !== "success") return { status: "indeterminate" };
    if (result.response.status === 201) {
      const decoded = await preview(result.response, 201, zCreateUserImportPreviewResponse);
      return decoded ? { status: "success", preview: decoded } : { status: "indeterminate" };
    }
    if (result.response.status === 422) {
      const payload = await readImportJson(result.response);
      const error = parseImportError(zUserImportApiError, payload, 422);
      const recovered =
        error?.code === "IMPORT_DRAFT_INVALID" && error.workflow !== undefined
          ? attachWorkflowEtag(error.workflow, result.response.headers.get("ETag"))
          : null;
      return recovered?.kind === "draft"
        ? { status: "mapping-rejected", draft: recovered.draft }
        : { status: "indeterminate" };
    }
    return classifyImportMutationFailure(result.response, zUserImportApiError);
  } catch {
    return { status: "indeterminate" };
  }
}

export async function returnPreviewToDraft(
  request: ApiRequest,
  previewId: string,
  etag: string,
): Promise<ReturnPreviewToDraftResult> {
  try {
    const result = await request(
      `/api/imports/users/previews/${encodeURIComponent(previewId)}/drafts`,
      {
        method: "POST",
        headers: { Accept: "application/json", "If-Match": etag },
      },
    );
    const auth = importRequestPassthrough(result);
    if (auth) return auth;
    if (result.kind !== "success") return { status: "indeterminate" };
    if (result.response.status === 201) {
      const decoded = await draft(result.response, 201, zReturnUserImportPreviewToDraftResponse);
      return decoded ? { status: "success", draft: decoded } : { status: "indeterminate" };
    }
    return classifyImportMutationFailure(result.response, zUserImportApiError);
  } catch {
    return { status: "indeterminate" };
  }
}

export async function revalidateImportPreview(
  request: ApiRequest,
  previewId: string,
  etag: string,
): Promise<RevalidateImportPreviewResult> {
  try {
    const result = await request(
      `/api/imports/users/previews/${encodeURIComponent(previewId)}/revalidations`,
      {
        method: "POST",
        headers: { Accept: "application/json", "If-Match": etag },
      },
    );
    const auth = importRequestPassthrough(result);
    if (auth) return auth;
    if (result.kind !== "success") return { status: "indeterminate" };
    if (result.response.status === 201) {
      const decoded = await preview(result.response, 201, zRevalidateUserImportPreviewResponse);
      return decoded ? { status: "success", preview: decoded } : { status: "indeterminate" };
    }
    return classifyImportMutationFailure(result.response, zUserImportApiError);
  } catch {
    return { status: "indeterminate" };
  }
}

export async function confirmImportPreview(
  request: ApiRequest,
  previewId: string,
  etag: string,
  idempotencyKey: string,
): Promise<ConfirmImportPreviewResult> {
  const outcome = await requestImportConfirmation(
    request,
    `/api/imports/users/previews/${encodeURIComponent(previewId)}/confirmations`,
    previewId,
    etag,
    idempotencyKey,
    zConfirmUserImportPreviewResponse,
    zUserImportApiError,
  );
  return outcome.status === "success"
    ? { status: "success", result: toUserImportConfirmationResult(outcome.result) }
    : outcome;
}

export function blankImportSettings(): UserImportDraftSettings {
  return {
    mappings: {
      fullNameTemplate: null,
      emailTemplate: null,
      jobRoleNameTemplate: null,
      managerEmailTemplate: null,
      teamNameTemplate: null,
      supplierNameTemplate: null,
      isAdminColumn: null,
      fixedIsAdmin: null,
    },
    existingEmailStrategy: "ERROR" satisfies ExistingEmailStrategy,
  };
}
