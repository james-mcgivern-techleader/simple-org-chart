import { describe, expect, it, vi } from "vitest";

import type { ApiRequest, ApiRequestResult } from "../../auth/session";
import {
  createImportDraft,
  confirmImportPreview,
  generateImportPreview,
  loadImportWorkflow,
  revalidateImportPreview,
  returnPreviewToDraft,
  updateImportDraftSettings,
} from "./api";
import type { UserImportDraftSettings } from "./model";

const draftId = "018f1f4e-7b2a-7c00-8000-000000000001";
const previewId = "018f1f4e-7b2a-7c00-8000-000000000002";
const draftEtag = `"draft:${draftId}:0"`;
const previewEtag = '"Abcdefghijklmnopqrstuvwxyz0123456789_-abcde"';
const idempotencyKey = "00000000-0000-4000-8000-000000000021";
const confirmationResult = {
  previewId,
  createdUsers: 12,
  updatedUsers: 4,
  createdJobRoles: 2,
  createdTeams: 1,
  organisationRevision: 43,
};
const settings: UserImportDraftSettings = {
  mappings: {
    fullNameTemplate: "{Name}", emailTemplate: "{Email}", jobRoleNameTemplate: "Engineer",
    managerEmailTemplate: null, teamNameTemplate: null, supplierNameTemplate: null,
    isAdminColumn: null, fixedIsAdmin: false,
  },
  existingEmailStrategy: "ERROR",
};
const draft = {
  id: draftId, etag: draftEtag, firstRow: "HEADER", parsedRowCount: 1,
  columns: [{ position: 1, header: "Name", token: "{Name}", samples: ["Ada"] }],
  settings, mappingSamples: {}, mappingErrors: [], clearedMappings: [],
};
const preview = {
  id: previewId, etag: previewEtag, firstRow: "HEADER", existingEmailStrategy: "ERROR",
  mappings: settings.mappings, capturedOrganisationRevision: 1, currentOrganisationRevision: 1,
  valid: true, stale: false, confirmed: false, confirmable: true, revalidatable: true,
  rows: [], errors: [], newTeams: [], newJobRoles: [],
  summary: { totalRows: 0, createRows: 0, replaceRows: 0, skipRows: 0, invalidRows: 0,
    errorCount: 0, overwriteRows: 0, newTeams: 0, newJobRoles: 0, proposedAdministratorCount: 1 },
};

function result(payload: unknown, status = 200, headers: HeadersInit = {}): ApiRequestResult {
  return { kind: "success", response: new Response(payload === undefined ? undefined : JSON.stringify(payload), {
    status, headers: { "Content-Type": "application/json", ...headers },
  }) };
}

describe("user import API", () => {
  it("confirms a preview with an exact empty POST and decodes its durable result", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(result(confirmationResult));

    await expect(confirmImportPreview(request, previewId, previewEtag, idempotencyKey))
      .resolves.toEqual({ status: "success", result: confirmationResult });
    expect(request).toHaveBeenCalledWith(`/api/user-import-previews/${previewId}/confirmation`, {
      method: "POST",
      headers: {
        Accept: "application/json",
        "If-Match": previewEtag,
        "Idempotency-Key": idempotencyKey,
      },
    });
    expect(request.mock.calls[0][1]).not.toHaveProperty("body");
  });

  it.each([
    [412, "USER_IMPORT_PREVIEW_PRECONDITION_FAILED", "stale"],
    [409, "USER_IMPORT_PREVIEW_NOT_CONFIRMABLE", "not-confirmable"],
    [409, "IDEMPOTENCY_KEY_REUSED", "key-reused"],
  ] as const)("maps confirmation HTTP %s %s to %s", async (status, code, expected) => {
    const path = `/api/user-import-previews/${previewId}/confirmation`;
    const request = vi.fn<ApiRequest>().mockResolvedValue(result({ status, code, message: "safe", path }, status));
    await expect(confirmImportPreview(request, previewId, previewEtag, idempotencyKey))
      .resolves.toEqual({ status: expected });
  });

  it("treats malformed success, generic server failure, and network failure as confirmation failures", async () => {
    for (const request of [
      vi.fn<ApiRequest>().mockResolvedValue(result({ ...confirmationResult, createdUsers: -1 })),
      vi.fn<ApiRequest>().mockResolvedValue(result({ status: 500, code: "USER_IMPORT_CONFIRMATION_FAILED",
        message: "failed", path: `/api/user-import-previews/${previewId}/confirmation` }, 500)),
      vi.fn<ApiRequest>().mockRejectedValue(new Error("network")),
    ]) {
      await expect(confirmImportPreview(request, previewId, previewEtag, idempotencyKey))
        .resolves.toEqual({ status: "failure", indeterminate: true });
    }
  });

  it("marks a well-formed non-retryable client rejection as definitive", async () => {
    const path = `/api/user-import-previews/${previewId}/confirmation`;
    const request = vi.fn<ApiRequest>().mockResolvedValue(result({
      status: 404, code: "USER_IMPORT_PREVIEW_NOT_FOUND", message: "not found", path,
    }, 404));
    await expect(confirmImportPreview(request, previewId, previewEtag, idempotencyKey))
      .resolves.toEqual({ status: "failure", indeterminate: false });
  });

  it("discovers an empty, draft, or preview workflow", async () => {
    await expect(loadImportWorkflow(vi.fn<ApiRequest>().mockResolvedValue(result(undefined, 204))))
      .resolves.toEqual({ status: "success", workflow: { kind: "empty" } });
    await expect(loadImportWorkflow(vi.fn<ApiRequest>().mockResolvedValue(result({ kind: "DRAFT", draft, preview: null }))))
      .resolves.toEqual({ status: "success", workflow: { kind: "draft", draft } });
    await expect(loadImportWorkflow(vi.fn<ApiRequest>().mockResolvedValue(result({ kind: "PREVIEW", draft: null, preview }))))
      .resolves.toEqual({ status: "success", workflow: { kind: "preview", preview } });
  });

  it("creates a draft with exact multipart parts and draft inheritance", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(result(draft, 201, { ETag: draftEtag }));
    const file = new File(["Name\nAda\n"], "people.csv", { type: "text/csv" });
    await expect(createImportDraft(request, file, "HEADER", { kind: "draft", id: draftId }))
      .resolves.toEqual({ status: "success", draft });
    const [path, init] = request.mock.calls[0];
    expect(path).toBe("/api/user-import-drafts");
    expect(init?.method).toBe("POST");
    expect(init?.headers).toEqual({ Accept: "application/json" });
    const body = init?.body as FormData;
    expect([...body.keys()]).toEqual(["file", "settings"]);
    expect(body.get("file")).toBe(file);
    expect(await (body.get("settings") as Blob).text()).toBe(JSON.stringify({ firstRow: "HEADER", inheritFromDraftId: draftId }));
  });

  it("uses preview inheritance for replacement upload", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(result(draft, 201, { ETag: draftEtag }));
    await createImportDraft(request, new File(["Ada"], "people.csv"), "DATA", { kind: "preview", id: previewId });
    const body = request.mock.calls[0][1]?.body as FormData;
    expect(await (body.get("settings") as Blob).text()).toBe(JSON.stringify({ firstRow: "DATA", inheritFromPreviewId: previewId }));
  });

  it("updates complete settings with the current draft ETag", async () => {
    const updated = { ...draft, etag: `"draft:${draftId}:1"`, settings };
    const request = vi.fn<ApiRequest>().mockResolvedValue(result(updated, 200, { ETag: updated.etag }));
    await expect(updateImportDraftSettings(request, draftId, draftEtag, settings))
      .resolves.toEqual({ status: "success", draft: updated });
    expect(request).toHaveBeenCalledWith(`/api/user-import-drafts/${draftId}/settings`, {
      method: "PUT",
      headers: { Accept: "application/json", "Content-Type": "application/json", "If-Match": draftEtag },
      body: JSON.stringify(settings),
    });
  });

  it("sends workflow transitions and revalidation without a body or body content type", async () => {
    const cases = [
      [() => generateImportPreview, `/api/user-import-drafts/${draftId}/previews`, draftId, draftEtag, preview, previewEtag],
      [() => returnPreviewToDraft, `/api/user-import-previews/${previewId}/drafts`, previewId, previewEtag, draft, draftEtag],
      [() => revalidateImportPreview, `/api/user-import-previews/${previewId}/revalidations`, previewId, undefined, preview, previewEtag],
    ] as const;
    for (const [getOperation, path, id, etag, payload, responseEtag] of cases) {
      const request = vi.fn<ApiRequest>().mockResolvedValue(result(payload, 201, { ETag: responseEtag }));
      const operation = getOperation();
      const outcome = etag === undefined
        ? await revalidateImportPreview(request, id)
        : await (operation as typeof generateImportPreview)(request, id, etag);
      expect(outcome.status).toBe("success");
      expect(request).toHaveBeenCalledWith(path, {
        method: "POST",
        headers: etag === undefined
          ? { Accept: "application/json" }
          : { Accept: "application/json", "If-Match": etag },
      });
    }
  });

  it("keeps upload rejection distinct from mapping rejection", async () => {
    const uploadIssue = { code: "MALFORMED_CSV", phase: "FILE", recordNumber: null, field: null,
      sourceHeader: null, sourceColumn: null, message: "CSV file is malformed" };
    const uploadRequest = vi.fn<ApiRequest>().mockResolvedValue(result({ status: 422,
      code: "USER_IMPORT_DRAFT_INVALID", message: "User import draft is invalid", path: "/api/user-import-drafts",
      issues: [uploadIssue] }, 422));
    await expect(createImportDraft(uploadRequest, new File(["bad"], "bad.csv"), "HEADER"))
      .resolves.toEqual({ status: "upload-rejected", issues: [uploadIssue] });

    const mappingRequest = vi.fn<ApiRequest>().mockResolvedValue(result({ ...draft,
      mappingErrors: [{ ...uploadIssue, code: "MISSING_MAPPING", phase: "MAPPING", field: "EMAIL",
        message: "Required import mapping is missing" }] }, 422, { ETag: draftEtag }));
    await expect(generateImportPreview(mappingRequest, draftId, draftEtag))
      .resolves.toMatchObject({ status: "mapping-rejected", draft: { id: draftId } });
  });

  it("distinguishes changed and stale responses", async () => {
    await expect(updateImportDraftSettings(vi.fn<ApiRequest>().mockResolvedValue(result({ status: 409,
      code: "USER_IMPORT_DRAFT_CHANGED", message: "changed", path: `/api/user-import-drafts/${draftId}/settings` }, 409)), draftId, draftEtag, settings))
      .resolves.toEqual({ status: "changed" });
    await expect(returnPreviewToDraft(vi.fn<ApiRequest>().mockResolvedValue(result({ status: 412,
      code: "USER_IMPORT_PREVIEW_PRECONDITION_FAILED", message: "changed",
      path: `/api/user-import-previews/${previewId}/drafts` }, 412)), previewId, previewEtag))
      .resolves.toEqual({ status: "changed" });
  });

  it.each(["anonymous", "access-denied"] as const)("passes through %s", async (kind) => {
    await expect(loadImportWorkflow(vi.fn<ApiRequest>().mockResolvedValue({ kind })))
      .resolves.toEqual({ status: kind });
  });

  it("treats ambiguous mutation outcomes as indeterminate", async () => {
    for (const request of [
      vi.fn<ApiRequest>().mockRejectedValue(new Error("network")),
      vi.fn<ApiRequest>().mockResolvedValue(result({ ...draft, id: "bad" }, 201, { ETag: draftEtag })),
      vi.fn<ApiRequest>().mockResolvedValue(result(draft, 201)),
      vi.fn<ApiRequest>().mockResolvedValue(result(draft, 201, { ETag: `"draft:${draftId}:9"` })),
    ]) {
      await expect(createImportDraft(request, new File(["Ada"], "people.csv"), "DATA"))
        .resolves.toEqual({ status: "indeterminate" });
    }
  });

  it.each([[], false, {}, { status: 400, code: 7, message: "bad", path: "/api/user-import-drafts" }])(
    "treats malformed JSON error envelope %j as indeterminate",
    async (payload) => {
      const request = vi.fn<ApiRequest>().mockResolvedValue(result(payload, 400));
      await expect(updateImportDraftSettings(request, draftId, draftEtag, settings))
        .resolves.toEqual({ status: "indeterminate" });
    },
  );

  it("fails workflow discovery safely on malformed JSON", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue({ kind: "success", response: new Response("not json") });
    await expect(loadImportWorkflow(request)).resolves.toEqual({ status: "failure" });
  });
});

