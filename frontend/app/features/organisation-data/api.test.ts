import { describe, expect, it, vi } from "vitest";

import type { ApiRequest, ApiRequestResult } from "../../auth/session";
import { confirmOrganisationImportPreview, createOrganisationImportDraft, exportOrganisation, generateOrganisationImportPreview, loadOrganisationImportWorkflow, revalidateOrganisationImportPreview, returnOrganisationPreviewToDraft, updateOrganisationImportResolutions } from "./api";
import { decision, draft, draftEtag, draftId, preview, previewEtag, previewId, unresolvedOccupantPreview } from "./fixtures";

const key = "00000000-0000-4000-8000-000000000021";
function response(payload: unknown, status = 200, headers: HeadersInit = {}): ApiRequestResult {
  return { kind: "success", response: new Response(payload === undefined ? undefined : JSON.stringify(payload), { status, headers: { "Content-Type": "application/json", ...headers } }) };
}

describe("organisation data API", () => {
  it("loads all server-authoritative workflow states including 204", async () => {
    await expect(loadOrganisationImportWorkflow(vi.fn<ApiRequest>().mockResolvedValue(response(undefined, 204)))).resolves.toEqual({ status: "success", workflow: { kind: "empty" } });
    await expect(loadOrganisationImportWorkflow(vi.fn<ApiRequest>().mockResolvedValue(response({ kind: "DRAFT", draft })))).resolves.toEqual({ status: "success", workflow: { kind: "draft", draft } });
    await expect(loadOrganisationImportWorkflow(vi.fn<ApiRequest>().mockResolvedValue(response({ kind: "PREVIEW", preview })))).resolves.toEqual({ status: "success", workflow: { kind: "preview", preview } });
  });

  it("uploads exact multipart settings and decodes fatal issues", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(response(draft, 201, { ETag: draftEtag }));
    const file = new File(["{}"], "organisation.json", { type: "application/json" });
    await expect(createOrganisationImportDraft(request, file, "ERROR")).resolves.toEqual({ status: "success", draft });
    const init = request.mock.calls[0][1]; const form = init?.body as FormData;
    expect(init?.headers).toEqual({ Accept: "application/json" });
    expect([...form.keys()]).toEqual(["file", "settings"]);
    expect(await (form.get("settings") as Blob).text()).toBe(JSON.stringify({ existingEmailStrategy: "ERROR" }));
    await expect(createOrganisationImportDraft(vi.fn<ApiRequest>().mockResolvedValue(response({ status: 422, code: "ORGANISATION_IMPORT_DRAFT_INVALID", message: "invalid", path: "/api/organisation-import-drafts", issues: [draft.issues[0]] }, 422)), file, "ERROR")).resolves.toEqual({ status: "upload-rejected", issues: draft.issues });
  });

  it("uses exact mutation headers, checks body/header ETags, and supports both revalidation variants", async () => {
    const request = vi.fn<ApiRequest>()
      .mockResolvedValueOnce(response(draft, 200, { ETag: draftEtag }))
      .mockResolvedValueOnce(response(preview, 201, { ETag: previewEtag }))
      .mockResolvedValueOnce(response(draft, 201, { ETag: draftEtag }))
      .mockResolvedValueOnce(response({ kind: "DRAFT", draft }, 201, { ETag: draftEtag }));
    await expect(updateOrganisationImportResolutions(request, draftId, draftEtag, "SKIP", [decision])).resolves.toEqual({ status: "success", draft });
    await expect(generateOrganisationImportPreview(request, draftId, draftEtag)).resolves.toEqual({ status: "success", preview });
    await expect(returnOrganisationPreviewToDraft(request, previewId, previewEtag)).resolves.toEqual({ status: "success", draft });
    await expect(revalidateOrganisationImportPreview(request, previewId, previewEtag)).resolves.toEqual({ status: "success", workflow: { kind: "draft", draft } });
    expect(request.mock.calls[0][1]).toMatchObject({ method: "PUT", headers: { "If-Match": draftEtag } });
    expect(request.mock.calls[1][1]).not.toHaveProperty("body");
    expect(request.mock.calls[3][1]).toMatchObject({ headers: { "If-Match": previewEtag } });
    await expect(updateOrganisationImportResolutions(vi.fn<ApiRequest>().mockResolvedValue(response({ ...draft, etag: '"other"' }, 200, { ETag: draftEtag })), draftId, draftEtag, "ERROR", [])).resolves.toEqual({ status: "indeterminate" });
    await expect(revalidateOrganisationImportPreview(vi.fn<ApiRequest>().mockResolvedValue(response({ kind: "PREVIEW", preview }, 201, { ETag: previewEtag })), previewId, previewEtag)).resolves.toEqual({ status: "success", workflow: { kind: "preview", preview } });
  });

  it("preserves exact confirmation semantics and classifies indeterminate outcomes", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(response({ previewId, createdPeople: 1, updatedPeople: 0, createdTeams: 1, recolouredTeams: 0, createdJobRoles: 0, createdPositions: 2, updatedPositions: 3, vacantPositions: 4, organisationRevision: 2 }));
    await expect(confirmOrganisationImportPreview(request, previewId, previewEtag, key)).resolves.toMatchObject({ status: "success" });
    expect(request).toHaveBeenCalledWith(`/api/organisation-import-previews/${previewId}/confirmation`, { method: "POST", headers: { Accept: "application/json", "If-Match": previewEtag, "Idempotency-Key": key } });
    for (const [status, code, expected] of [[412, "ORGANISATION_IMPORT_PREVIEW_PRECONDITION_FAILED", "stale"], [409, "ORGANISATION_IMPORT_PREVIEW_NOT_CONFIRMABLE", "not-confirmable"], [409, "IDEMPOTENCY_KEY_REUSED", "key-reused"]] as const) {
      await expect(confirmOrganisationImportPreview(vi.fn<ApiRequest>().mockResolvedValue(response({ status, code, message: "safe", path: "/api/x" }, status)), previewId, previewEtag, key)).resolves.toEqual({ status: expected });
    }
    await expect(confirmOrganisationImportPreview(vi.fn<ApiRequest>().mockResolvedValue(response({}, 500)), previewId, previewEtag, key)).resolves.toEqual({ status: "failure", indeterminate: true });
    await expect(confirmOrganisationImportPreview(vi.fn<ApiRequest>().mockRejectedValue(new Error("network")), previewId, previewEtag, key)).resolves.toEqual({ status: "failure", indeterminate: true });
  });

  it("distinguishes changed mutations from malformed and authentication failures", async () => {
    await expect(generateOrganisationImportPreview(vi.fn<ApiRequest>().mockResolvedValue(response({ status: 412, code: "ORGANISATION_IMPORT_DRAFT_CHANGED", message: "changed", path: "/api/x" }, 412)), draftId, draftEtag)).resolves.toEqual({ status: "changed" });
    await expect(loadOrganisationImportWorkflow(vi.fn<ApiRequest>().mockResolvedValue({ kind: "anonymous" }))).resolves.toEqual({ status: "anonymous" });
    await expect(loadOrganisationImportWorkflow(vi.fn<ApiRequest>().mockResolvedValue(response({ kind: "DRAFT", draft, extra: true })))).resolves.toEqual({ status: "failure" });
  });

  it("returns a safe export filename and refuses unsafe content-disposition values", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue({ kind: "success", response: new Response("{}", { status: 200, headers: { "Content-Disposition": 'attachment; filename="simple-org-chart.json"' } }) });
    await expect(exportOrganisation(request)).resolves.toMatchObject({ status: "success", filename: "simple-org-chart.json" });
    const hostile = vi.fn<ApiRequest>().mockResolvedValue({ kind: "success", response: new Response("{}", { status: 200, headers: { "Content-Disposition": 'attachment; filename="../../evil.json"' } }) });
    await expect(exportOrganisation(hostile)).resolves.toMatchObject({ status: "success", filename: "organisation-data.json" });
  });
});

it("rejects a successful receipt for a different preview without discarding pending recovery", async () => {
  const request = vi.fn<ApiRequest>().mockResolvedValue(response({ previewId: draftId, createdPeople: 0, updatedPeople: 0, createdTeams: 0, recolouredTeams: 0, createdJobRoles: 0, createdPositions: 1, updatedPositions: 2, vacantPositions: 3, organisationRevision: 2 }));
  await expect(confirmOrganisationImportPreview(request, previewId, previewEtag, key)).resolves.toEqual({ status: "failure", indeterminate: true });
});

it("fails safely on malformed position responses across discovery, preview generation and confirmation", async () => {
  const malformed = { ...preview, positions: [{ ...preview.positions[0], after: { ...preview.positions[0].after, occupantName: null } }] };
  await expect(loadOrganisationImportWorkflow(vi.fn<ApiRequest>().mockResolvedValue(response({ kind: "PREVIEW", preview: malformed })))).resolves.toEqual({ status: "failure" });
  await expect(generateOrganisationImportPreview(vi.fn<ApiRequest>().mockResolvedValue(response(malformed, 201, { ETag: previewEtag })), draftId, draftEtag)).resolves.toEqual({ status: "indeterminate" });
  await expect(revalidateOrganisationImportPreview(vi.fn<ApiRequest>().mockResolvedValue(response({ kind: "PREVIEW", preview: malformed }, 201, { ETag: previewEtag })), previewId, previewEtag)).resolves.toEqual({ status: "indeterminate" });
  const receipt = { previewId, createdPeople: 0, updatedPeople: 0, createdTeams: 0, recolouredTeams: 0, createdJobRoles: 0, organisationRevision: 2 };
  await expect(confirmOrganisationImportPreview(vi.fn<ApiRequest>().mockResolvedValue(response(receipt)), previewId, previewEtag, key)).resolves.toEqual({ status: "failure", indeterminate: true });
});

it("decodes the real unresolved-occupant preview across generation, discovery and revalidation", async () => {
  const request = vi.fn<ApiRequest>()
    .mockResolvedValueOnce(response(unresolvedOccupantPreview, 201, { ETag: unresolvedOccupantPreview.etag }))
    .mockResolvedValueOnce(response({ kind: "PREVIEW", preview: unresolvedOccupantPreview }))
    .mockResolvedValueOnce(response({ kind: "PREVIEW", preview: unresolvedOccupantPreview }, 201, { ETag: unresolvedOccupantPreview.etag }));
  await expect(generateOrganisationImportPreview(request, draftId, draftEtag)).resolves.toEqual({ status: "success", preview: unresolvedOccupantPreview });
  await expect(loadOrganisationImportWorkflow(request)).resolves.toEqual({ status: "success", workflow: { kind: "preview", preview: unresolvedOccupantPreview } });
  await expect(revalidateOrganisationImportPreview(request, previewId, unresolvedOccupantPreview.etag)).resolves.toEqual({ status: "success", workflow: { kind: "preview", preview: unresolvedOccupantPreview } });
});
