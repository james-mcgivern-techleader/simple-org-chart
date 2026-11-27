import type { ApiRequest, ApiRequestResult } from "../../auth/session";
import {
  type ConfirmImportResult,
  type ImportErrorEnvelope,
  type ImportMutationFailure,
  type ImportRequestPassthrough,
  type ImportWorkflow,
  isRecord,
  isStrongEtag,
} from "./model";

const errorKeys = new Set(["status", "code", "message", "path", "issues", "workflow"]);

export async function readImportJson(response: Response): Promise<unknown | null> {
  try {
    return await response.json() as unknown;
  } catch {
    return null;
  }
}

export function importRequestPassthrough(result: ApiRequestResult): ImportRequestPassthrough | null {
  return result.kind === "anonymous" || result.kind === "access-denied" ? { status: result.kind } : null;
}

export function decodeImportError(value: unknown, responseStatus: number): ImportErrorEnvelope | null {
  if (!isRecord(value)
    || Object.keys(value).some((key) => !errorKeys.has(key))
    || value.status !== responseStatus
    || typeof value.code !== "string" || value.code.length === 0
    || typeof value.message !== "string"
    || typeof value.path !== "string") return null;
  return {
    status: responseStatus,
    code: value.code,
    message: value.message,
    path: value.path,
    ...(Object.hasOwn(value, "issues") ? { issues: value.issues } : {}),
    ...(Object.hasOwn(value, "workflow") ? { workflow: value.workflow } : {}),
  };
}

export function decodeWorkflowEnvelope<D, P>(
  value: unknown,
  headerEtag: string | null,
  decodeDraft: (value: unknown) => D | null,
  decodePreview: (value: unknown) => P | null,
): ImportWorkflow<D, P> | null {
  if (!isRecord(value)) return null;
  if (Object.keys(value).length === 1 && value.kind === "empty") return { kind: "empty" };
  if (!isStrongEtag(headerEtag)) return null;
  if (Object.keys(value).length === 2 && value.kind === "draft" && Object.hasOwn(value, "draft")) {
    const draft = decodeDraft(value.draft);
    return draft === null ? null : { kind: "draft", draft: { ...draft, etag: headerEtag } };
  }
  if (Object.keys(value).length === 2 && value.kind === "preview" && Object.hasOwn(value, "preview")) {
    const preview = decodePreview(value.preview);
    return preview === null ? null : { kind: "preview", preview: { ...preview, etag: headerEtag } };
  }
  return null;
}

export async function decodeWorkflowResponse<D, P>(
  response: Response,
  decodeDraft: (value: unknown) => D | null,
  decodePreview: (value: unknown) => P | null,
): Promise<ImportWorkflow<D, P> | null> {
  return decodeWorkflowEnvelope(
    await readImportJson(response), response.headers.get("ETag"), decodeDraft, decodePreview,
  );
}

export async function classifyImportMutationFailure(response: Response): Promise<ImportMutationFailure> {
  if (response.status >= 500) return { status: "indeterminate" };
  const error = decodeImportError(await readImportJson(response), response.status);
  if (error === null) return { status: "indeterminate" };
  if ((response.status === 409 && error.code === "IMPORT_WORKFLOW_CHANGED")
    || (response.status === 412 && error.code === "IMPORT_PRECONDITION_FAILED")) {
    return { status: "changed" };
  }
  return { status: "failure" };
}

export async function requestImportConfirmation<R extends { previewId: string }>(
  request: ApiRequest,
  path: string,
  previewId: string,
  etag: string,
  idempotencyKey: string,
  decodeResult: (value: unknown) => R | null,
): Promise<ConfirmImportResult<R>> {
  try {
    const result = await request(path, {
      method: "POST",
      headers: { Accept: "application/json", "If-Match": etag, "Idempotency-Key": idempotencyKey },
    });
    if (result.kind !== "success") return { status: "failure", indeterminate: false };
    if (result.response.status === 200) {
      const decoded = decodeResult(await readImportJson(result.response));
      return decoded !== null && decoded.previewId === previewId
        ? { status: "success", result: decoded }
        : { status: "failure", indeterminate: true };
    }
    if (result.response.status >= 500) return { status: "failure", indeterminate: true };
    const error = decodeImportError(await readImportJson(result.response), result.response.status);
    if (error === null) return { status: "failure", indeterminate: true };
    if (result.response.status === 412 && error.code === "IMPORT_PRECONDITION_FAILED") {
      return { status: "stale" };
    }
    if (result.response.status === 409 && error.code === "IMPORT_PREVIEW_NOT_CONFIRMABLE") {
      return { status: "not-confirmable" };
    }
    if (result.response.status === 409 && error.code === "IDEMPOTENCY_KEY_REUSED") {
      return { status: "key-reused" };
    }
    return { status: "failure", indeterminate: false };
  } catch {
    return { status: "failure", indeterminate: true };
  }
}
