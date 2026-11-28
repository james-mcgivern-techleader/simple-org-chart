import { describe, expect, it, vi } from "vitest";

import {
  zConfirmUserImportPreviewResponse,
  zGetUserImportWorkflowResponse,
  zUserImportApiError,
} from "../../api/generated/zod.gen";
import type { ApiRequest } from "../../auth/session";
import {
  classifyImportMutationFailure,
  parseImportError,
  parseWorkflowResponse,
  requestImportConfirmation,
} from "./protocol";

const draftId = "018f1f4e-7b2a-7c00-8000-000000000001";
const previewId = "018f1f4e-7b2a-7c00-8000-000000000002";
const otherPreviewId = "018f1f4e-7b2a-7c00-8000-000000000003";
const key = "00000000-0000-4000-8000-000000000021";
const etag = '"strong-etag"';
const mappings = {
  fullNameTemplate: null,
  emailTemplate: null,
  jobRoleNameTemplate: null,
  managerEmailTemplate: null,
  teamNameTemplate: null,
  supplierNameTemplate: null,
  isAdminColumn: null,
  fixedIsAdmin: false,
};
const draft = {
  id: draftId,
  firstRow: "HEADER",
  parsedRowCount: 0,
  columns: [],
  settings: { mappings, existingEmailStrategy: "ERROR" },
  mappingSamples: {},
  mappingErrors: [],
  clearedMappings: [],
};
const preview = {
  id: previewId,
  firstRow: "HEADER",
  existingEmailStrategy: "ERROR",
  mappings,
  capturedOrganisationRevision: 1,
  currentOrganisationRevision: 1,
  valid: false,
  stale: true,
  confirmed: true,
  confirmable: true,
  rows: [],
  errors: [],
  newTeams: [],
  newJobRoles: [],
  summary: {
    totalRows: 99,
    createRows: 2,
    replaceRows: 0,
    skipRows: 0,
    invalidRows: 0,
    errorCount: 0,
    overwriteRows: 0,
    newTeams: 0,
    newJobRoles: 0,
    proposedAdministratorCount: 1,
  },
};
const receipt = {
  previewId,
  organisationRevision: 2,
  summary: { createdUsers: 1, updatedUsers: 0, createdTeams: 0, createdJobRoles: 0 },
};
const error = {
  status: 412,
  code: "IMPORT_PRECONDITION_FAILED",
  message: "changed",
  path: "/api/x",
};
function response(payload: unknown, status = 200, responseEtag?: string): Response {
  return new Response(JSON.stringify(payload), {
    status,
    headers: {
      "Content-Type": "application/json",
      ...(responseEtag === undefined ? {} : { ETag: responseEtag }),
    },
  });
}

function workflow(payload: unknown, responseEtag?: string) {
  return parseWorkflowResponse(
    response(payload, 200, responseEtag),
    zGetUserImportWorkflowResponse,
  );
}

describe("shared import workflow protocol", () => {
  it("attaches a strong header ETag after parsing concrete generated user workflows", async () => {
    await expect(workflow({ kind: "empty", extra: true })).resolves.toEqual({ kind: "empty" });
    await expect(
      workflow({ kind: "draft", draft: { ...draft, extra: true }, extra: true }, etag),
    ).resolves.toEqual({ kind: "draft", draft: { ...draft, etag } });
    await expect(
      workflow({ kind: "preview", preview: { ...preview, extra: true }, extra: true }, etag),
    ).resolves.toEqual({ kind: "preview", preview: { ...preview, etag } });
  });

  it.each([
    { kind: "empty", draft: null },
    { kind: "empty", preview: null },
    { kind: "draft" },
    { kind: "draft", draft: null },
    { kind: "draft", draft: { ...draft, parsedRowCount: undefined } },
    { kind: "draft", draft: { ...draft, columns: "none" } },
    { kind: "preview", preview: null },
    { kind: "preview", preview: { ...preview, summary: undefined } },
    { kind: "preview", preview: { ...preview, valid: "true" } },
    { kind: "DRAFT", draft },
  ])("fails malformed or unrepresentable workflow %#", async (payload) => {
    await expect(workflow(payload, etag)).resolves.toBeNull();
  });

  it("allows absent optional envelope fields and required nullable mapping fields", async () => {
    await expect(workflow({ kind: "draft", draft }, etag)).resolves.toEqual({
      kind: "draft",
      draft: { ...draft, etag },
    });
    await expect(
      workflow(
        {
          kind: "draft",
          draft: {
            ...draft,
            settings: { ...draft.settings, mappings: { ...mappings, emailTemplate: undefined } },
          },
        },
        etag,
      ),
    ).resolves.toBeNull();
  });

  it.each([undefined, `W/${etag}`, '"one", "two"', '"bad space"'])(
    "fails missing or malformed workflow ETag %s",
    async (header) => {
      await expect(workflow({ kind: "draft", draft }, header)).resolves.toBeNull();
      await expect(workflow({ kind: "preview", preview }, header)).resolves.toBeNull();
    },
  );

  it("validates documented error issues and workflows while accepting additive fields", () => {
    const payload = {
      status: 422,
      code: "IMPORT_DRAFT_INVALID",
      message: "invalid",
      path: "/api/x",
      issues: [],
      workflow: { kind: "draft", draft },
      extra: true,
    };
    expect(parseImportError(zUserImportApiError, payload, 422)).toMatchObject({
      code: "IMPORT_DRAFT_INVALID",
      workflow: { draft },
    });
    expect(parseImportError(zUserImportApiError, { ...payload, issues: [{}] }, 422)).toBeNull();
    expect(
      parseImportError(
        zUserImportApiError,
        { ...payload, workflow: { kind: "draft", draft: null } },
        422,
      ),
    ).toBeNull();
  });

  it.each([
    [412, { ...error, extra: true }, "changed"],
    [409, { ...error, status: 409, code: "IMPORT_WORKFLOW_CHANGED", extra: true }, "changed"],
    [404, { ...error, status: 404, code: "IMPORT_DRAFT_NOT_FOUND" }, "failure"],
    [400, { ...error, status: 400, code: "FUTURE_ERROR" }, "failure"],
    [400, { ...error, status: 400, code: 7 }, "indeterminate"],
    [400, { ...error, status: 400, message: undefined }, "indeterminate"],
    [400, error, "indeterminate"],
    [500, {}, "indeterminate"],
  ] as const)("classifies mutation response %# safely", async (status, payload, expected) => {
    await expect(
      classifyImportMutationFailure(response(payload, status), zUserImportApiError),
    ).resolves.toEqual({ status: expected });
  });

  it("sends the ETag and idempotency key with an empty POST and accepts an extended receipt", async () => {
    const request = vi
      .fn<ApiRequest>()
      .mockResolvedValue({ kind: "success", response: response({ ...receipt, extra: true }) });
    await expect(
      requestImportConfirmation(
        request,
        "/api/x",
        previewId,
        etag,
        key,
        zConfirmUserImportPreviewResponse,
        zUserImportApiError,
      ),
    ).resolves.toEqual({ status: "success", result: receipt });
    expect(request).toHaveBeenCalledWith("/api/x", {
      method: "POST",
      headers: { Accept: "application/json", "If-Match": etag, "Idempotency-Key": key },
    });
  });

  it.each([
    { ...receipt, previewId: otherPreviewId },
    { ...receipt, previewId: undefined },
    { ...receipt, summary: { ...receipt.summary, createdUsers: "1" } },
    { ...receipt, summary: { ...receipt.summary, updatedUsers: undefined } },
  ])("keeps mismatched or malformed receipts indeterminate %#", async (payload) => {
    const request = vi
      .fn<ApiRequest>()
      .mockResolvedValue({ kind: "success", response: response(payload) });
    await expect(
      requestImportConfirmation(
        request,
        "/api/x",
        previewId,
        etag,
        key,
        zConfirmUserImportPreviewResponse,
        zUserImportApiError,
      ),
    ).resolves.toEqual({ status: "failure", indeterminate: true });
  });

  it.each([
    [412, "IMPORT_PRECONDITION_FAILED", { status: "stale" }],
    [409, "IMPORT_PREVIEW_NOT_CONFIRMABLE", { status: "not-confirmable" }],
    [409, "IDEMPOTENCY_KEY_REUSED", { status: "key-reused" }],
    [400, "FUTURE_ERROR", { status: "failure", indeterminate: false }],
    [400, 7, { status: "failure", indeterminate: true }],
    [500, "IMPORT_CONFIRMATION_FAILED", { status: "failure", indeterminate: true }],
  ] as const)("classifies extended confirmation response %#", async (status, code, expected) => {
    const request = vi.fn<ApiRequest>().mockResolvedValue({
      kind: "success",
      response: response(
        {
          status,
          code,
          message: "safe",
          path: "/api/x",
          extra: true,
        },
        status,
      ),
    });
    await expect(
      requestImportConfirmation(
        request,
        "/api/x",
        previewId,
        etag,
        key,
        zConfirmUserImportPreviewResponse,
        zUserImportApiError,
      ),
    ).resolves.toEqual(expected);
  });
});
