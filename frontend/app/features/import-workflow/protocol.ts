import type { z } from "zod";

import { zApiError, zStrongEtag } from "../../api/generated/zod.gen";
import { parseApiResponse } from "../../api/parse-response";
import type { ApiRequest, ApiRequestResult } from "../../auth/session";
import {
  type ConfirmImportResult,
  type ImportErrorEnvelope,
  type ImportMutationFailure,
  type ImportRequestPassthrough,
  type ImportWorkflow,
  type ImportWorkflowPayload,
} from "./model";

export async function readImportJson(response: Response): Promise<unknown | null> {
  try {
    return (await response.json()) as unknown;
  } catch {
    return null;
  }
}

export function importRequestPassthrough(
  result: ApiRequestResult,
): ImportRequestPassthrough | null {
  return result.kind === "anonymous" || result.kind === "access-denied"
    ? { status: result.kind }
    : null;
}

export function parseImportError<E extends ImportErrorEnvelope>(
  schema: z.ZodType<E>,
  value: unknown,
  responseStatus: number,
): E | null {
  const error = parseApiResponse(schema, value);
  return error?.status === responseStatus ? error : null;
}

export function attachWorkflowEtag<D, P>(
  parsedWorkflow: ImportWorkflowPayload<D, P>,
  headerEtag: string | null,
): ImportWorkflow<D, P> | null {
  if (parsedWorkflow.kind === "empty") return { kind: "empty" };
  const etag = parseApiResponse(zStrongEtag, headerEtag);
  if (etag === null) return null;
  // A missing active body cannot be represented by the local discriminated state.
  if (parsedWorkflow.kind === "draft" && parsedWorkflow.draft !== undefined) {
    return { kind: "draft", draft: { ...parsedWorkflow.draft, etag } };
  }
  if (parsedWorkflow.kind === "preview" && parsedWorkflow.preview !== undefined) {
    return { kind: "preview", preview: { ...parsedWorkflow.preview, etag } };
  }
  return null;
}

export async function parseWorkflowResponse<D, P>(
  response: Response,
  schema: z.ZodType<ImportWorkflowPayload<D, P>>,
): Promise<ImportWorkflow<D, P> | null> {
  const parsed = parseApiResponse(schema, await readImportJson(response));
  return parsed === null ? null : attachWorkflowEtag(parsed, response.headers.get("ETag"));
}

export async function classifyImportMutationFailure(
  response: Response,
  errorSchema: z.ZodType<ImportErrorEnvelope>,
): Promise<ImportMutationFailure> {
  if (response.status >= 500) return { status: "indeterminate" };
  const error = parseImportError(errorSchema, await readImportJson(response), response.status);
  if (error === null) return { status: "indeterminate" };
  if (
    (response.status === 409 && error.code === "IMPORT_WORKFLOW_CHANGED") ||
    (response.status === 412 && error.code === "IMPORT_PRECONDITION_FAILED")
  ) {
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
  responseSchema: z.ZodType<R>,
  errorSchema: z.ZodType<ImportErrorEnvelope> = zApiError,
): Promise<ConfirmImportResult<R>> {
  try {
    const result = await request(path, {
      method: "POST",
      headers: { Accept: "application/json", "If-Match": etag, "Idempotency-Key": idempotencyKey },
    });
    if (result.kind !== "success") return { status: "failure", indeterminate: false };
    if (result.response.status === 200) {
      const decoded = parseApiResponse(responseSchema, await readImportJson(result.response));
      return decoded !== null && decoded.previewId === previewId
        ? { status: "success", result: decoded }
        : { status: "failure", indeterminate: true };
    }
    if (result.response.status >= 500) return { status: "failure", indeterminate: true };
    const error = parseImportError(
      errorSchema,
      await readImportJson(result.response),
      result.response.status,
    );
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
