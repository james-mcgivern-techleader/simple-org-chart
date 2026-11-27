import { describe, expect, it, vi } from "vitest";

import type { ApiRequest } from "../../auth/session";
import {
  classifyImportMutationFailure,
  decodeImportError,
  decodeWorkflowResponse,
  requestImportConfirmation,
} from "./protocol";

const draftId = "018f1f4e-7b2a-7c00-8000-000000000001";
const previewId = "018f1f4e-7b2a-7c00-8000-000000000002";
const otherPreviewId = "018f1f4e-7b2a-7c00-8000-000000000003";
const key = "00000000-0000-4000-8000-000000000021";
const etag = '"strong-etag"';

const decodeDraft = (value: unknown) => value !== null && typeof value === "object"
  && Object.keys(value).length === 1 && "id" in value && value.id === draftId ? { id: draftId } : null;
const decodePreview = (value: unknown) => value !== null && typeof value === "object"
  && Object.keys(value).length === 1 && "id" in value && value.id === previewId ? { id: previewId } : null;

function response(payload: unknown, status = 200, responseEtag?: string): Response {
  return new Response(JSON.stringify(payload), {
    status,
    headers: {
      "Content-Type": "application/json",
      ...(responseEtag === undefined ? {} : { ETag: responseEtag }),
    },
  });
}

describe("shared import workflow protocol", () => {
  it("decodes exact empty, draft, and preview envelopes and attaches the header ETag", async () => {
    await expect(decodeWorkflowResponse(response({ kind: "empty" }), decodeDraft, decodePreview))
      .resolves.toEqual({ kind: "empty" });
    await expect(decodeWorkflowResponse(
      response({ kind: "draft", draft: { id: draftId } }, 200, etag), decodeDraft, decodePreview,
    )).resolves.toEqual({ kind: "draft", draft: { id: draftId, etag } });
    await expect(decodeWorkflowResponse(
      response({ kind: "preview", preview: { id: previewId } }, 200, etag), decodeDraft, decodePreview,
    )).resolves.toEqual({ kind: "preview", preview: { id: previewId, etag } });
  });

  it.each([
    [{ kind: "DRAFT", draft: { id: draftId } }, etag],
    [{ kind: "draft", draft: { id: draftId }, preview: null }, etag],
    [{ kind: "draft", draft: { id: draftId, etag } }, etag],
    [{ kind: "draft", draft: { id: draftId } }, undefined],
    [{ kind: "draft", draft: { id: draftId } }, `W/${etag}`],
    [{ kind: "draft", draft: { id: draftId } }, '"one", "two"'],
  ])("rejects malformed workflow payload/header %#", async (payload, responseEtag) => {
    await expect(decodeWorkflowResponse(
      response(payload, 200, responseEtag), decodeDraft, decodePreview,
    )).resolves.toBeNull();
  });

  it("decodes required error fields with documented issues/workflow extensions", () => {
    const workflow = { kind: "draft", draft: { id: draftId } };
    expect(decodeImportError({
      status: 422,
      code: "IMPORT_DRAFT_INVALID",
      message: "invalid",
      path: "/api/imports/users/drafts/{draftId}/previews",
      issues: [{ code: "MISSING_MAPPING" }],
      workflow,
    }, 422)).toEqual({
      status: 422,
      code: "IMPORT_DRAFT_INVALID",
      message: "invalid",
      path: "/api/imports/users/drafts/{draftId}/previews",
      issues: [{ code: "MISSING_MAPPING" }],
      workflow,
    });
    expect(decodeImportError({ status: 400, code: "", message: "bad", path: "/api/x" }, 400)).toBeNull();
    expect(decodeImportError({ status: 400, code: "INVALID_REQUEST", message: "bad", path: "/api/x", secret: true }, 400)).toBeNull();
  });

  it("classifies canonical changed, definitive, malformed, and server failures", async () => {
    await expect(classifyImportMutationFailure(response({
      status: 412, code: "IMPORT_PRECONDITION_FAILED", message: "changed", path: "/api/x",
    }, 412))).resolves.toEqual({ status: "changed" });
    await expect(classifyImportMutationFailure(response({
      status: 409, code: "IMPORT_WORKFLOW_CHANGED", message: "changed", path: "/api/x",
    }, 409))).resolves.toEqual({ status: "changed" });
    await expect(classifyImportMutationFailure(response({
      status: 404, code: "IMPORT_DRAFT_NOT_FOUND", message: "missing", path: "/api/x",
    }, 404))).resolves.toEqual({ status: "failure" });
    await expect(classifyImportMutationFailure(response({}, 500))).resolves.toEqual({ status: "indeterminate" });
    await expect(classifyImportMutationFailure(response({}, 400))).resolves.toEqual({ status: "indeterminate" });
  });

  it("sends an exact empty confirmation request and validates the receipt preview ID", async () => {
    const receipt = { previewId, organisationRevision: 2, summary: { created: 1 } };
    const request = vi.fn<ApiRequest>().mockResolvedValue({ kind: "success", response: response(receipt) });
    const decodeReceipt = (value: unknown) => value !== null && typeof value === "object"
      && "previewId" in value && typeof value.previewId === "string" ? value as typeof receipt : null;

    await expect(requestImportConfirmation(
      request, `/api/imports/users/previews/${previewId}/confirmations`, previewId, etag, key, decodeReceipt,
    )).resolves.toEqual({ status: "success", result: receipt });
    expect(request.mock.calls[0][1]).toEqual({
      method: "POST",
      headers: { Accept: "application/json", "If-Match": etag, "Idempotency-Key": key },
    });
    expect(request.mock.calls[0][1]).not.toHaveProperty("body");

    request.mockResolvedValueOnce({ kind: "success", response: response({ ...receipt, previewId: otherPreviewId }) });
    await expect(requestImportConfirmation(
      request, `/api/imports/users/previews/${previewId}/confirmations`, previewId, etag, key, decodeReceipt,
    )).resolves.toEqual({ status: "failure", indeterminate: true });
  });

  it.each([
    [412, "IMPORT_PRECONDITION_FAILED", "stale"],
    [409, "IMPORT_PREVIEW_NOT_CONFIRMABLE", "not-confirmable"],
    [409, "IDEMPOTENCY_KEY_REUSED", "key-reused"],
  ] as const)("classifies confirmation %s %s", async (status, code, expected) => {
    const request = vi.fn<ApiRequest>().mockResolvedValue({ kind: "success", response: response({
      status, code, message: "safe", path: "/api/x",
    }, status) });
    await expect(requestImportConfirmation(
      request, "/api/x", previewId, etag, key, () => null,
    )).resolves.toEqual({ status: expected });
  });
});
