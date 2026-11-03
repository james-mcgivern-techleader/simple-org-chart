import type { ApiRequest, ApiRequestResult } from "../../auth/session";
import {
  decodeImportIssue,
  decodeUserImportConfirmationResult,
  decodeUserImportDraft,
  decodeUserImportPreview,
  decodeUserImportWorkflow,
  type ExistingEmailStrategy,
  type FirstRow,
  type UserImportDraft,
  type UserImportDraftSettings,
  type UserImportIssue,
  type UserImportConfirmationResult,
  type UserImportPreview,
  type UserImportWorkflow,
} from "./model";

type RequestPassthrough = { status: "anonymous" } | { status: "access-denied" };
export type LoadImportWorkflowResult =
  | { status: "success"; workflow: UserImportWorkflow }
  | RequestPassthrough
  | { status: "failure" };
export type ImportMutationFailure =
  | RequestPassthrough
  | { status: "changed" }
  | { status: "failure" }
  | { status: "indeterminate" };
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
export type ConfirmImportPreviewResult =
  | { status: "success"; result: UserImportConfirmationResult }
  | { status: "stale" }
  | { status: "not-confirmable" }
  | { status: "key-reused" }
  | { status: "failure"; indeterminate: boolean };
export type ImportInheritance = { kind: "draft" | "preview"; id: string };

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

async function readJson(response: Response): Promise<unknown | null> {
  try {
    return await response.json() as unknown;
  } catch {
    return null;
  }
}

function passthrough(result: ApiRequestResult): RequestPassthrough | null {
  return result.kind === "anonymous" || result.kind === "access-denied" ? { status: result.kind } : null;
}

function isChanged(value: unknown): boolean {
  return isRecord(value) && (
    value.code === "USER_IMPORT_DRAFT_CHANGED"
    || value.code === "USER_IMPORT_PREVIEW_CHANGED"
    || value.code === "USER_IMPORT_PREVIEW_PRECONDITION_FAILED"
  );
}

function isErrorEnvelope(value: unknown, responseStatus: number): value is Record<string, unknown> {
  return isRecord(value)
    && value.status === responseStatus
    && typeof value.code === "string" && value.code.length > 0
    && typeof value.message === "string"
    && typeof value.path === "string";
}

async function mutationFailure(response: Response): Promise<ImportMutationFailure> {
  if (response.status >= 500) return { status: "indeterminate" };
  const payload = await readJson(response);
  if (!isErrorEnvelope(payload, response.status)) return { status: "indeterminate" };
  if ((response.status === 409 || response.status === 412) && isChanged(payload)) return { status: "changed" };
  return { status: "failure" };
}

async function decodeMutationSuccess<T extends { etag: string }>(
  response: Response,
  expectedStatus: number,
  decoder: (value: unknown) => T | null,
): Promise<T | null> {
  if (response.status !== expectedStatus) return null;
  const payload = await readJson(response);
  const decoded = decoder(payload);
  const headerEtag = response.headers.get("ETag");
  return decoded && headerEtag === decoded.etag ? decoded : null;
}

export async function loadImportWorkflow(request: ApiRequest): Promise<LoadImportWorkflowResult> {
  try {
    const result = await request("/api/user-import-workflow", { method: "GET", headers: { Accept: "application/json" } });
    const auth = passthrough(result);
    if (auth) return auth;
    if (result.kind !== "success") return { status: "failure" };
    if (result.response.status === 204) return { status: "success", workflow: { kind: "empty" } };
    if (result.response.status !== 200) return { status: "failure" };
    const workflow = decodeUserImportWorkflow(await readJson(result.response));
    return workflow ? { status: "success", workflow } : { status: "failure" };
  } catch {
    return { status: "failure" };
  }
}

function decodeUploadIssues(value: unknown): UserImportIssue[] | null {
  if (!isRecord(value) || value.code !== "USER_IMPORT_DRAFT_INVALID" || !Array.isArray(value.issues)) return null;
  const issues: UserImportIssue[] = [];
  for (const item of value.issues) {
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
    const result = await request("/api/user-import-drafts", {
      method: "POST", headers: { Accept: "application/json" }, body: form,
    });
    const auth = passthrough(result);
    if (auth) return auth;
    if (result.kind !== "success") return { status: "indeterminate" };
    if (result.response.status === 201) {
      const draft = await decodeMutationSuccess(result.response, 201, decodeUserImportDraft);
      return draft ? { status: "success", draft } : { status: "indeterminate" };
    }
    if (result.response.status === 422) {
      const issues = decodeUploadIssues(await readJson(result.response));
      return issues ? { status: "upload-rejected", issues } : { status: "indeterminate" };
    }
    return mutationFailure(result.response);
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
    const result = await request(`/api/user-import-drafts/${encodeURIComponent(draftId)}/settings`, {
      method: "PUT",
      headers: { Accept: "application/json", "Content-Type": "application/json", "If-Match": etag },
      body: JSON.stringify(settings),
    });
    const auth = passthrough(result);
    if (auth) return auth;
    if (result.kind !== "success") return { status: "indeterminate" };
    if (result.response.status === 200) {
      const draft = await decodeMutationSuccess(result.response, 200, decodeUserImportDraft);
      return draft ? { status: "success", draft } : { status: "indeterminate" };
    }
    return mutationFailure(result.response);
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
    const result = await request(`/api/user-import-drafts/${encodeURIComponent(draftId)}/previews`, {
      method: "POST", headers: { Accept: "application/json", "If-Match": etag },
    });
    const auth = passthrough(result);
    if (auth) return auth;
    if (result.kind !== "success") return { status: "indeterminate" };
    if (result.response.status === 201) {
      const preview = await decodeMutationSuccess(result.response, 201, decodeUserImportPreview);
      return preview ? { status: "success", preview } : { status: "indeterminate" };
    }
    if (result.response.status === 422) {
      const draft = await decodeMutationSuccess(result.response, 422, decodeUserImportDraft);
      return draft ? { status: "mapping-rejected", draft } : { status: "indeterminate" };
    }
    return mutationFailure(result.response);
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
    const result = await request(`/api/user-import-previews/${encodeURIComponent(previewId)}/drafts`, {
      method: "POST", headers: { Accept: "application/json", "If-Match": etag },
    });
    const auth = passthrough(result);
    if (auth) return auth;
    if (result.kind !== "success") return { status: "indeterminate" };
    if (result.response.status === 201) {
      const draft = await decodeMutationSuccess(result.response, 201, decodeUserImportDraft);
      return draft ? { status: "success", draft } : { status: "indeterminate" };
    }
    return mutationFailure(result.response);
  } catch {
    return { status: "indeterminate" };
  }
}

export async function revalidateImportPreview(
  request: ApiRequest,
  previewId: string,
): Promise<RevalidateImportPreviewResult> {
  try {
    const result = await request(`/api/user-import-previews/${encodeURIComponent(previewId)}/revalidations`, {
      method: "POST", headers: { Accept: "application/json" },
    });
    const auth = passthrough(result);
    if (auth) return auth;
    if (result.kind !== "success") return { status: "indeterminate" };
    if (result.response.status === 201) {
      const preview = await decodeMutationSuccess(result.response, 201, decodeUserImportPreview);
      return preview ? { status: "success", preview } : { status: "indeterminate" };
    }
    return mutationFailure(result.response);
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
  try {
    const result = await request(`/api/user-import-previews/${encodeURIComponent(previewId)}/confirmation`, {
      method: "POST",
      headers: {
        Accept: "application/json",
        "If-Match": etag,
        "Idempotency-Key": idempotencyKey,
      },
    });
    if (result.kind !== "success") return { status: "failure", indeterminate: false };
    if (result.response.status === 200) {
      const decoded = decodeUserImportConfirmationResult(await readJson(result.response));
      return decoded ? { status: "success", result: decoded } : { status: "failure", indeterminate: true };
    }
    if (result.response.status >= 500) return { status: "failure", indeterminate: true };
    const payload = await readJson(result.response);
    if (!isErrorEnvelope(payload, result.response.status)) return { status: "failure", indeterminate: true };
    if (result.response.status === 412 && payload.code === "USER_IMPORT_PREVIEW_PRECONDITION_FAILED") {
      return { status: "stale" };
    }
    if (result.response.status === 409 && payload.code === "USER_IMPORT_PREVIEW_NOT_CONFIRMABLE") {
      return { status: "not-confirmable" };
    }
    if (result.response.status === 409 && payload.code === "IDEMPOTENCY_KEY_REUSED") {
      return { status: "key-reused" };
    }
    return { status: "failure", indeterminate: false };
  } catch {
    return { status: "failure", indeterminate: true };
  }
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

