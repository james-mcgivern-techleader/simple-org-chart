import type { ApiRequest } from "../../auth/session";
import type {
  ConfirmImportResult,
  ImportMutationFailure as SharedImportMutationFailure,
  ImportRequestPassthrough,
} from "../import-workflow/model";
import {
  classifyImportMutationFailure,
  decodeImportError,
  decodeWorkflowEnvelope,
  decodeWorkflowResponse,
  importRequestPassthrough,
  readImportJson,
  requestImportConfirmation,
} from "../import-workflow/protocol";
import {
  decodeImportIssue,
  decodeUserImportConfirmationResult,
  decodeUserImportDraft,
  decodeUserImportPreview,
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
  | { status: "success"; workflow: UserImportWorkflow }
  | RequestPassthrough
  | { status: "failure" };
export type CreateImportDraftResult =
  | { status: "success"; draft: UserImportDraft }
  | { status: "upload-rejected"; issues: UserImportIssue[] }
  | ImportMutationFailure;
export type UpdateImportDraftResult = { status: "success"; draft: UserImportDraft } | ImportMutationFailure;
export type GenerateImportPreviewResult =
  | { status: "success"; preview: UserImportPreview }
  | { status: "mapping-rejected"; draft: UserImportDraft }
  | ImportMutationFailure;
export type ReturnPreviewToDraftResult = { status: "success"; draft: UserImportDraft } | ImportMutationFailure;
export type RevalidateImportPreviewResult = { status: "success"; preview: UserImportPreview } | ImportMutationFailure;
export type ConfirmImportPreviewResult = ConfirmImportResult<UserImportConfirmationResult>;
export type ImportInheritance = { kind: "draft" | "preview"; id: string };

async function workflow(response: Response): Promise<UserImportWorkflow | null> {
  return decodeWorkflowResponse(response, decodeUserImportDraft, decodeUserImportPreview);
}

async function draft(response: Response, status: number): Promise<UserImportDraft | null> {
  if (response.status !== status) return null;
  const decoded = await workflow(response);
  return decoded?.kind === "draft" ? decoded.draft : null;
}

async function preview(response: Response, status: number): Promise<UserImportPreview | null> {
  if (response.status !== status) return null;
  const decoded = await workflow(response);
  return decoded?.kind === "preview" ? decoded.preview : null;
}

export async function loadImportWorkflow(request: ApiRequest): Promise<LoadImportWorkflowResult> {
  try {
    const result = await request("/api/imports/users/workflow", {
      method: "GET", headers: { Accept: "application/json" },
    });
    const auth = importRequestPassthrough(result);
    if (auth) return auth;
    if (result.kind !== "success" || result.response.status !== 200) return { status: "failure" };
    const decoded = await workflow(result.response);
    return decoded ? { status: "success", workflow: decoded } : { status: "failure" };
  } catch {
    return { status: "failure" };
  }
}

function decodeUploadIssues(value: unknown): UserImportIssue[] | null {
  const error = decodeImportError(value, 422);
  if (error?.code !== "IMPORT_DRAFT_INVALID" || !Array.isArray(error.issues)) return null;
  const issues: UserImportIssue[] = [];
  for (const item of error.issues) {
    const issue = decodeImportIssue(item);
    if (!issue) return null;
    issues.push(issue);
  }
  return issues;
}

export async function createImportDraft(
  request: ApiRequest,
  file: File,
  firstRow: FirstRow,
  inheritFrom?: ImportInheritance,
): Promise<CreateImportDraftResult> {
  const settings: { firstRow: FirstRow; inheritFromDraftId?: string; inheritFromPreviewId?: string } = { firstRow };
  if (inheritFrom?.kind === "draft") settings.inheritFromDraftId = inheritFrom.id;
  if (inheritFrom?.kind === "preview") settings.inheritFromPreviewId = inheritFrom.id;
  const form = new FormData();
  form.append("file", file);
  form.append("settings", new Blob([JSON.stringify(settings)], { type: "application/json" }));
  try {
    const result = await request("/api/imports/users/drafts", {
      method: "POST", headers: { Accept: "application/json" }, body: form,
    });
    const auth = importRequestPassthrough(result);
    if (auth) return auth;
    if (result.kind !== "success") return { status: "indeterminate" };
    if (result.response.status === 201) {
      const decoded = await draft(result.response, 201);
      return decoded ? { status: "success", draft: decoded } : { status: "indeterminate" };
    }
    if (result.response.status === 422) {
      const issues = decodeUploadIssues(await readImportJson(result.response));
      return issues ? { status: "upload-rejected", issues } : { status: "indeterminate" };
    }
    return classifyImportMutationFailure(result.response);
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
      body: JSON.stringify(settings),
    });
    const auth = importRequestPassthrough(result);
    if (auth) return auth;
    if (result.kind !== "success") return { status: "indeterminate" };
    if (result.response.status === 200) {
      const decoded = await draft(result.response, 200);
      return decoded ? { status: "success", draft: decoded } : { status: "indeterminate" };
    }
    return classifyImportMutationFailure(result.response);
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
    const result = await request(`/api/imports/users/drafts/${encodeURIComponent(draftId)}/previews`, {
      method: "POST", headers: { Accept: "application/json", "If-Match": etag },
    });
    const auth = importRequestPassthrough(result);
    if (auth) return auth;
    if (result.kind !== "success") return { status: "indeterminate" };
    if (result.response.status === 201) {
      const decoded = await preview(result.response, 201);
      return decoded ? { status: "success", preview: decoded } : { status: "indeterminate" };
    }
    if (result.response.status === 422) {
      const payload = await readImportJson(result.response);
      const error = decodeImportError(payload, 422);
      const recovered = error?.code === "IMPORT_DRAFT_INVALID"
        ? decodeWorkflowEnvelope(error.workflow, result.response.headers.get("ETag"),
          decodeUserImportDraft, decodeUserImportPreview)
        : null;
      return recovered?.kind === "draft"
        ? { status: "mapping-rejected", draft: recovered.draft }
        : { status: "indeterminate" };
    }
    return classifyImportMutationFailure(result.response);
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
    const result = await request(`/api/imports/users/previews/${encodeURIComponent(previewId)}/drafts`, {
      method: "POST", headers: { Accept: "application/json", "If-Match": etag },
    });
    const auth = importRequestPassthrough(result);
    if (auth) return auth;
    if (result.kind !== "success") return { status: "indeterminate" };
    if (result.response.status === 201) {
      const decoded = await draft(result.response, 201);
      return decoded ? { status: "success", draft: decoded } : { status: "indeterminate" };
    }
    return classifyImportMutationFailure(result.response);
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
    const result = await request(`/api/imports/users/previews/${encodeURIComponent(previewId)}/revalidations`, {
      method: "POST", headers: { Accept: "application/json", "If-Match": etag },
    });
    const auth = importRequestPassthrough(result);
    if (auth) return auth;
    if (result.kind !== "success") return { status: "indeterminate" };
    if (result.response.status === 201) {
      const decoded = await preview(result.response, 201);
      return decoded ? { status: "success", preview: decoded } : { status: "indeterminate" };
    }
    return classifyImportMutationFailure(result.response);
  } catch {
    return { status: "indeterminate" };
  }
}

export function confirmImportPreview(
  request: ApiRequest,
  previewId: string,
  etag: string,
  idempotencyKey: string,
): Promise<ConfirmImportPreviewResult> {
  return requestImportConfirmation(
    request,
    `/api/imports/users/previews/${encodeURIComponent(previewId)}/confirmations`,
    previewId,
    etag,
    idempotencyKey,
    decodeUserImportConfirmationResult,
  );
}

export function blankImportSettings(): UserImportDraftSettings {
  return {
    mappings: {
      fullNameTemplate: null, emailTemplate: null, jobRoleNameTemplate: null,
      managerEmailTemplate: null, teamNameTemplate: null, supplierNameTemplate: null,
      isAdminColumn: null, fixedIsAdmin: null,
    },
    existingEmailStrategy: "ERROR" satisfies ExistingEmailStrategy,
  };
}
