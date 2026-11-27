import { describe, expect, it, vi } from "vitest";

import type { ApiRequest, ApiRequestResult } from "../../auth/session";
import { confirmOrganisationImportPreview, createOrganisationImportDraft, exportOrganisation, generateOrganisationImportPreview, loadOrganisationImportWorkflow, revalidateOrganisationImportPreview, returnOrganisationPreviewToDraft, updateOrganisationImportResolutions } from "./api";
import { decision, draft, draftEtag, draftId, preview, previewEtag, previewId, unresolvedOccupantPreview } from "./fixtures";

const key = "00000000-0000-4000-8000-000000000021";
const { etag: _draftEtag, ...draftPayload } = draft;
const { etag: _previewEtag, ...previewPayload } = preview;
const { etag: _unresolvedEtag, ...unresolvedOccupantPreviewPayload } = unresolvedOccupantPreview;
void _draftEtag;
void _previewEtag;
void _unresolvedEtag;
const draftEnvelope = { kind: "draft", draft: draftPayload };
const previewEnvelope = { kind: "preview", preview: previewPayload };
const unresolvedEnvelope = { kind: "preview", preview: unresolvedOccupantPreviewPayload };
const confirmation = {
  previewId,
  organisationRevision: 2,
  summary: {
    createdPeople: 1,
    updatedPeople: 0,
    createdTeams: 1,
    recolouredTeams: 0,
    createdJobRoles: 0,
    createdPositions: 2,
    updatedPositions: 3,
    vacantPositions: 4,
  },
};
function response(payload: unknown, status = 200, headers: HeadersInit = {}): ApiRequestResult {
  return { kind: "success", response: new Response(payload === undefined ? undefined : JSON.stringify(payload), { status, headers: { "Content-Type": "application/json", ...headers } }) };
}

describe("organisation data API", () => {
  it("loads all server-authoritative workflow states", async () => {
    await expect(loadOrganisationImportWorkflow(vi.fn<ApiRequest>().mockResolvedValue(response({ kind: "empty" })))).resolves.toEqual({ status: "success", workflow: { kind: "empty" } });
    await expect(loadOrganisationImportWorkflow(vi.fn<ApiRequest>().mockResolvedValue(response(draftEnvelope, 200, { ETag: draftEtag })))).resolves.toEqual({ status: "success", workflow: { kind: "draft", draft } });
    await expect(loadOrganisationImportWorkflow(vi.fn<ApiRequest>().mockResolvedValue(response(previewEnvelope, 200, { ETag: previewEtag })))).resolves.toEqual({ status: "success", workflow: { kind: "preview", preview } });
  });

  it("uploads exact multipart settings and decodes fatal issues", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(response(draftEnvelope, 201, { ETag: draftEtag }));
    const file = new File(["{}"], "organisation.json", { type: "application/json" });
    await expect(createOrganisationImportDraft(request, file, "ERROR")).resolves.toEqual({ status: "success", draft });
    const init = request.mock.calls[0][1]; const form = init?.body as FormData;
    expect(init?.headers).toEqual({ Accept: "application/json" });
    expect([...form.keys()]).toEqual(["file", "settings"]);
    expect(await (form.get("settings") as Blob).text()).toBe(JSON.stringify({ existingEmailStrategy: "ERROR" }));
    await expect(createOrganisationImportDraft(vi.fn<ApiRequest>().mockResolvedValue(response({ status: 422, code: "IMPORT_DRAFT_INVALID", message: "invalid", path: "/api/imports/organisation/drafts", issues: [draft.issues[0]] }, 422)), file, "ERROR")).resolves.toEqual({ status: "upload-rejected", issues: draft.issues });
  });

  it("uses exact mutation headers, checks body/header ETags, and supports both revalidation variants", async () => {
    const request = vi.fn<ApiRequest>()
      .mockResolvedValueOnce(response(draftEnvelope, 200, { ETag: draftEtag }))
      .mockResolvedValueOnce(response(previewEnvelope, 201, { ETag: previewEtag }))
      .mockResolvedValueOnce(response(draftEnvelope, 201, { ETag: draftEtag }))
      .mockResolvedValueOnce(response(draftEnvelope, 201, { ETag: draftEtag }));
    await expect(updateOrganisationImportResolutions(request, draftId, draftEtag, "SKIP", [decision])).resolves.toEqual({ status: "success", draft });
    await expect(generateOrganisationImportPreview(request, draftId, draftEtag)).resolves.toEqual({ status: "success", preview });
    await expect(returnOrganisationPreviewToDraft(request, previewId, previewEtag)).resolves.toEqual({ status: "success", draft });
    await expect(revalidateOrganisationImportPreview(request, previewId, previewEtag)).resolves.toEqual({ status: "success", workflow: { kind: "draft", draft } });
    expect(request.mock.calls[0][1]).toMatchObject({ method: "PUT", headers: { "If-Match": draftEtag } });
    expect(request.mock.calls[1][1]).not.toHaveProperty("body");
    expect(request.mock.calls[3][1]).toMatchObject({ headers: { "If-Match": previewEtag } });
    await expect(updateOrganisationImportResolutions(vi.fn<ApiRequest>().mockResolvedValue(response({ kind: "draft", draft: { ...draftPayload, id: "bad" } }, 200, { ETag: draftEtag })), draftId, draftEtag, "ERROR", [])).resolves.toEqual({ status: "indeterminate" });
    await expect(revalidateOrganisationImportPreview(vi.fn<ApiRequest>().mockResolvedValue(response(previewEnvelope, 201, { ETag: previewEtag })), previewId, previewEtag)).resolves.toEqual({ status: "success", workflow: { kind: "preview", preview } });
  });

  it("preserves exact confirmation semantics and classifies indeterminate outcomes", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(response(confirmation));
    await expect(confirmOrganisationImportPreview(request, previewId, previewEtag, key)).resolves.toMatchObject({ status: "success" });
    expect(request).toHaveBeenCalledWith(`/api/imports/organisation/previews/${previewId}/confirmations`, { method: "POST", headers: { Accept: "application/json", "If-Match": previewEtag, "Idempotency-Key": key } });
    for (const [status, code, expected] of [[412, "IMPORT_PRECONDITION_FAILED", "stale"], [409, "IMPORT_PREVIEW_NOT_CONFIRMABLE", "not-confirmable"], [409, "IDEMPOTENCY_KEY_REUSED", "key-reused"]] as const) {
      await expect(confirmOrganisationImportPreview(vi.fn<ApiRequest>().mockResolvedValue(response({ status, code, message: "safe", path: "/api/x" }, status)), previewId, previewEtag, key)).resolves.toEqual({ status: expected });
    }
    await expect(confirmOrganisationImportPreview(vi.fn<ApiRequest>().mockResolvedValue(response({}, 500)), previewId, previewEtag, key)).resolves.toEqual({ status: "failure", indeterminate: true });
    await expect(confirmOrganisationImportPreview(vi.fn<ApiRequest>().mockRejectedValue(new Error("network")), previewId, previewEtag, key)).resolves.toEqual({ status: "failure", indeterminate: true });
  });

  it("distinguishes changed mutations from malformed and authentication failures", async () => {
    await expect(generateOrganisationImportPreview(vi.fn<ApiRequest>().mockResolvedValue(response({ status: 412, code: "IMPORT_PRECONDITION_FAILED", message: "changed", path: "/api/x" }, 412)), draftId, draftEtag)).resolves.toEqual({ status: "changed" });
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
  const request = vi.fn<ApiRequest>().mockResolvedValue(response({
    previewId: draftId,
    organisationRevision: 2,
    summary: { createdPeople: 0, updatedPeople: 0, createdTeams: 0, recolouredTeams: 0,
      createdJobRoles: 0, createdPositions: 1, updatedPositions: 2, vacantPositions: 3 },
  }));
  await expect(confirmOrganisationImportPreview(request, previewId, previewEtag, key)).resolves.toEqual({ status: "failure", indeterminate: true });
});

it("fails safely on malformed position responses across discovery, preview generation and confirmation", async () => {
  const malformed = { ...previewPayload, positions: [{ ...preview.positions[0], after: { ...preview.positions[0].after, occupantName: null } }] };
  const malformedEnvelope = { kind: "preview", preview: malformed };
  await expect(loadOrganisationImportWorkflow(vi.fn<ApiRequest>().mockResolvedValue(response(malformedEnvelope, 200, { ETag: previewEtag })))).resolves.toEqual({ status: "failure" });
  await expect(generateOrganisationImportPreview(vi.fn<ApiRequest>().mockResolvedValue(response(malformedEnvelope, 201, { ETag: previewEtag })), draftId, draftEtag)).resolves.toEqual({ status: "indeterminate" });
  await expect(revalidateOrganisationImportPreview(vi.fn<ApiRequest>().mockResolvedValue(response(malformedEnvelope, 201, { ETag: previewEtag })), previewId, previewEtag)).resolves.toEqual({ status: "indeterminate" });
  const receipt = { previewId, organisationRevision: 2,
    summary: { createdPeople: 0, updatedPeople: 0, createdTeams: 0, recolouredTeams: 0, createdJobRoles: 0 } };
  await expect(confirmOrganisationImportPreview(vi.fn<ApiRequest>().mockResolvedValue(response(receipt)), previewId, previewEtag, key)).resolves.toEqual({ status: "failure", indeterminate: true });
});

it("decodes the real unresolved-occupant preview across generation, discovery and revalidation", async () => {
  const request = vi.fn<ApiRequest>()
    .mockResolvedValueOnce(response(unresolvedEnvelope, 201, { ETag: unresolvedOccupantPreview.etag }))
    .mockResolvedValueOnce(response(unresolvedEnvelope, 200, { ETag: unresolvedOccupantPreview.etag }))
    .mockResolvedValueOnce(response(unresolvedEnvelope, 201, { ETag: unresolvedOccupantPreview.etag }));
  await expect(generateOrganisationImportPreview(request, draftId, draftEtag)).resolves.toEqual({ status: "success", preview: unresolvedOccupantPreview });
  await expect(loadOrganisationImportWorkflow(request)).resolves.toEqual({ status: "success", workflow: { kind: "preview", preview: unresolvedOccupantPreview } });
  await expect(revalidateOrganisationImportPreview(request, previewId, unresolvedOccupantPreview.etag)).resolves.toEqual({ status: "success", workflow: { kind: "preview", preview: unresolvedOccupantPreview } });
});
