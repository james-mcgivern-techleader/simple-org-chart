import { describe, expect, it, vi } from "vitest";

import type { ApiRequest, ApiRequestResult } from "../../auth/session";
import {
  confirmOrganisationImportPreview,
  createOrganisationImportDraft,
  exportOrganisation,
  generateOrganisationImportPreview,
  loadOrganisationImportWorkflow,
  revalidateOrganisationImportPreview,
  returnOrganisationPreviewToDraft,
  updateOrganisationImportResolutions,
} from "./api";
import {
  decision,
  draft,
  draftEtag,
  draftId,
  issue,
  catalogueRow,
  positionRow,
  preview,
  previewEtag,
  previewId,
  unresolvedOccupantPreview,
} from "./fixtures";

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
  return {
    kind: "success",
    response: new Response(payload === undefined ? undefined : JSON.stringify(payload), {
      status,
      headers: { "Content-Type": "application/json", ...headers },
    }),
  };
}

describe("organisation data API", () => {
  it("loads and generates previews with imported UUIDs regardless of version and variant bits", async () => {
    const importedPreview = {
      ...previewPayload,
      positions: [
        {
          ...positionRow,
          after: {
            ...positionRow.after,
            id: "80000000-0000-0000-0000-000000000001",
            managerPositionId: "80000000-0000-0000-0000-000000000002",
          },
        },
      ],
    };
    const envelope = { kind: "preview", preview: importedPreview };
    const request = vi
      .fn<ApiRequest>()
      .mockResolvedValueOnce(response(envelope, 200, { ETag: previewEtag }))
      .mockResolvedValueOnce(response(envelope, 201, { ETag: previewEtag }));
    await expect(loadOrganisationImportWorkflow(request)).resolves.toEqual({
      status: "success",
      workflow: { kind: "preview", preview: { ...importedPreview, etag: previewEtag } },
    });
    await expect(generateOrganisationImportPreview(request, draftId, draftEtag)).resolves.toEqual({
      status: "success",
      preview: { ...importedPreview, etag: previewEtag },
    });
  });

  it("loads all server-authoritative workflow states", async () => {
    await expect(
      loadOrganisationImportWorkflow(
        vi.fn<ApiRequest>().mockResolvedValue(response({ kind: "empty" })),
      ),
    ).resolves.toEqual({ status: "success", workflow: { kind: "empty" } });
    await expect(
      loadOrganisationImportWorkflow(
        vi.fn<ApiRequest>().mockResolvedValue(response(draftEnvelope, 200, { ETag: draftEtag })),
      ),
    ).resolves.toEqual({ status: "success", workflow: { kind: "draft", draft } });
    await expect(
      loadOrganisationImportWorkflow(
        vi
          .fn<ApiRequest>()
          .mockResolvedValue(response(previewEnvelope, 200, { ETag: previewEtag })),
      ),
    ).resolves.toEqual({ status: "success", workflow: { kind: "preview", preview } });
  });

  it("uploads exact multipart settings and decodes fatal issues", async () => {
    const request = vi
      .fn<ApiRequest>()
      .mockResolvedValue(response(draftEnvelope, 201, { ETag: draftEtag }));
    const file = new File(["{}"], "organisation.json", { type: "application/json" });
    await expect(createOrganisationImportDraft(request, file, "ERROR")).resolves.toEqual({
      status: "success",
      draft,
    });
    const init = request.mock.calls[0][1];
    const form = init?.body as FormData;
    expect(init?.headers).toEqual({ Accept: "application/json" });
    expect([...form.keys()]).toEqual(["file", "settings"]);
    expect(JSON.parse(await (form.get("settings") as Blob).text())).toEqual({
      existingEmailStrategy: "ERROR",
    });
    await expect(
      createOrganisationImportDraft(
        vi.fn<ApiRequest>().mockResolvedValue(
          response(
            {
              status: 422,
              code: "IMPORT_DRAFT_INVALID",
              message: "invalid",
              path: "/api/imports/organisation/drafts",
              issues: [draft.issues[0]],
            },
            422,
          ),
        ),
        file,
        "ERROR",
      ),
    ).resolves.toEqual({ status: "upload-rejected", issues: draft.issues });
  });

  it("treats malformed creation success, 5xx, and thrown transport failures as indeterminate", async () => {
    const file = new File(["{}"], "organisation.json", { type: "application/json" });
    const requests = [
      vi.fn<ApiRequest>().mockResolvedValue(response({}, 201)),
      vi.fn<ApiRequest>().mockResolvedValue(response({}, 500)),
      vi.fn<ApiRequest>().mockRejectedValue(new Error("network")),
    ];

    for (const request of requests) {
      await expect(createOrganisationImportDraft(request, file, "ERROR")).resolves.toEqual({
        status: "indeterminate",
      });
    }
  });

  it("uses exact mutation headers, checks body/header ETags, and supports both revalidation variants", async () => {
    const request = vi
      .fn<ApiRequest>()
      .mockResolvedValueOnce(response(draftEnvelope, 200, { ETag: draftEtag }))
      .mockResolvedValueOnce(response(previewEnvelope, 201, { ETag: previewEtag }))
      .mockResolvedValueOnce(response(draftEnvelope, 201, { ETag: draftEtag }))
      .mockResolvedValueOnce(response(draftEnvelope, 201, { ETag: draftEtag }));
    await expect(
      updateOrganisationImportResolutions(request, draftId, draftEtag, "SKIP", [decision]),
    ).resolves.toEqual({ status: "success", draft });
    await expect(generateOrganisationImportPreview(request, draftId, draftEtag)).resolves.toEqual({
      status: "success",
      preview,
    });
    await expect(
      returnOrganisationPreviewToDraft(request, previewId, previewEtag),
    ).resolves.toEqual({ status: "success", draft });
    await expect(
      revalidateOrganisationImportPreview(request, previewId, previewEtag),
    ).resolves.toEqual({ status: "success", workflow: { kind: "draft", draft } });
    expect(request.mock.calls[0][1]).toMatchObject({
      method: "PUT",
      headers: { "If-Match": draftEtag },
    });
    expect(request.mock.calls[1][1]).not.toHaveProperty("body");
    expect(request.mock.calls[3][1]).toMatchObject({ headers: { "If-Match": previewEtag } });
    await expect(
      updateOrganisationImportResolutions(
        vi.fn<ApiRequest>().mockResolvedValue(
          response({ kind: "draft", draft: { ...draftPayload, id: "bad" } }, 200, {
            ETag: draftEtag,
          }),
        ),
        draftId,
        draftEtag,
        "ERROR",
        [],
      ),
    ).resolves.toEqual({ status: "indeterminate" });
    await expect(
      revalidateOrganisationImportPreview(
        vi
          .fn<ApiRequest>()
          .mockResolvedValue(response(previewEnvelope, 201, { ETag: previewEtag })),
        previewId,
        previewEtag,
      ),
    ).resolves.toEqual({ status: "success", workflow: { kind: "preview", preview } });
  });

  it("preserves exact confirmation semantics and classifies indeterminate outcomes", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(response(confirmation));
    await expect(
      confirmOrganisationImportPreview(request, previewId, previewEtag, key),
    ).resolves.toMatchObject({ status: "success" });
    expect(request).toHaveBeenCalledWith(
      `/api/imports/organisation/previews/${previewId}/confirmations`,
      {
        method: "POST",
        headers: { Accept: "application/json", "If-Match": previewEtag, "Idempotency-Key": key },
      },
    );
    for (const [status, code, expected] of [
      [412, "IMPORT_PRECONDITION_FAILED", "stale"],
      [409, "IMPORT_PREVIEW_NOT_CONFIRMABLE", "not-confirmable"],
      [409, "IDEMPOTENCY_KEY_REUSED", "key-reused"],
    ] as const) {
      await expect(
        confirmOrganisationImportPreview(
          vi
            .fn<ApiRequest>()
            .mockResolvedValue(response({ status, code, message: "safe", path: "/api/x" }, status)),
          previewId,
          previewEtag,
          key,
        ),
      ).resolves.toEqual({ status: expected });
    }
    await expect(
      confirmOrganisationImportPreview(
        vi.fn<ApiRequest>().mockResolvedValue(response({}, 500)),
        previewId,
        previewEtag,
        key,
      ),
    ).resolves.toEqual({ status: "failure", indeterminate: true });
    await expect(
      confirmOrganisationImportPreview(
        vi.fn<ApiRequest>().mockRejectedValue(new Error("network")),
        previewId,
        previewEtag,
        key,
      ),
    ).resolves.toEqual({ status: "failure", indeterminate: true });
  });

  it("distinguishes changed mutations from malformed and authentication failures", async () => {
    await expect(
      generateOrganisationImportPreview(
        vi.fn<ApiRequest>().mockResolvedValue(
          response(
            {
              status: 412,
              code: "IMPORT_PRECONDITION_FAILED",
              message: "changed",
              path: "/api/x",
            },
            412,
          ),
        ),
        draftId,
        draftEtag,
      ),
    ).resolves.toEqual({ status: "changed" });
    await expect(
      loadOrganisationImportWorkflow(vi.fn<ApiRequest>().mockResolvedValue({ kind: "anonymous" })),
    ).resolves.toEqual({ status: "anonymous" });
    await expect(
      loadOrganisationImportWorkflow(
        vi.fn<ApiRequest>().mockResolvedValue(response({ kind: "DRAFT", draft, extra: true })),
      ),
    ).resolves.toEqual({ status: "failure" });
  });

  it("returns a safe export filename and refuses unsafe content-disposition values", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue({
      kind: "success",
      response: new Response("{}", {
        status: 200,
        headers: { "Content-Disposition": 'attachment; filename="simple-org-chart.json"' },
      }),
    });
    await expect(exportOrganisation(request)).resolves.toMatchObject({
      status: "success",
      filename: "simple-org-chart.json",
    });
    const hostile = vi.fn<ApiRequest>().mockResolvedValue({
      kind: "success",
      response: new Response("{}", {
        status: 200,
        headers: { "Content-Disposition": 'attachment; filename="../../evil.json"' },
      }),
    });
    await expect(exportOrganisation(hostile)).resolves.toMatchObject({
      status: "success",
      filename: "organisation-data.json",
    });
  });
});

it("rejects a successful receipt for a different preview without discarding pending recovery", async () => {
  const request = vi.fn<ApiRequest>().mockResolvedValue(
    response({
      previewId: draftId,
      organisationRevision: 2,
      summary: {
        createdPeople: 0,
        updatedPeople: 0,
        createdTeams: 0,
        recolouredTeams: 0,
        createdJobRoles: 0,
        createdPositions: 1,
        updatedPositions: 2,
        vacantPositions: 3,
      },
    }),
  );
  await expect(
    confirmOrganisationImportPreview(request, previewId, previewEtag, key),
  ).resolves.toEqual({ status: "failure", indeterminate: true });
});

it("fails safely on malformed position responses across discovery, preview generation and confirmation", async () => {
  const malformed = {
    ...previewPayload,
    positions: [
      { ...preview.positions[0], after: { ...preview.positions[0].after, occupantName: 42 } },
    ],
  };
  const malformedEnvelope = { kind: "preview", preview: malformed };
  await expect(
    loadOrganisationImportWorkflow(
      vi
        .fn<ApiRequest>()
        .mockResolvedValue(response(malformedEnvelope, 200, { ETag: previewEtag })),
    ),
  ).resolves.toEqual({ status: "failure" });
  await expect(
    generateOrganisationImportPreview(
      vi
        .fn<ApiRequest>()
        .mockResolvedValue(response(malformedEnvelope, 201, { ETag: previewEtag })),
      draftId,
      draftEtag,
    ),
  ).resolves.toEqual({ status: "indeterminate" });
  await expect(
    revalidateOrganisationImportPreview(
      vi
        .fn<ApiRequest>()
        .mockResolvedValue(response(malformedEnvelope, 201, { ETag: previewEtag })),
      previewId,
      previewEtag,
    ),
  ).resolves.toEqual({ status: "indeterminate" });
  const receipt = {
    previewId,
    organisationRevision: 2,
    summary: {
      createdPeople: 0,
      updatedPeople: 0,
      createdTeams: 0,
      recolouredTeams: 0,
      createdJobRoles: 0,
    },
  };
  await expect(
    confirmOrganisationImportPreview(
      vi.fn<ApiRequest>().mockResolvedValue(response(receipt)),
      previewId,
      previewEtag,
      key,
    ),
  ).resolves.toEqual({ status: "failure", indeterminate: true });
});

it("decodes the real unresolved-occupant preview across generation, discovery and revalidation", async () => {
  const request = vi
    .fn<ApiRequest>()
    .mockResolvedValueOnce(
      response(unresolvedEnvelope, 201, { ETag: unresolvedOccupantPreview.etag }),
    )
    .mockResolvedValueOnce(
      response(unresolvedEnvelope, 200, { ETag: unresolvedOccupantPreview.etag }),
    )
    .mockResolvedValueOnce(
      response(unresolvedEnvelope, 201, { ETag: unresolvedOccupantPreview.etag }),
    );
  await expect(generateOrganisationImportPreview(request, draftId, draftEtag)).resolves.toEqual({
    status: "success",
    preview: unresolvedOccupantPreview,
  });
  await expect(loadOrganisationImportWorkflow(request)).resolves.toEqual({
    status: "success",
    workflow: { kind: "preview", preview: unresolvedOccupantPreview },
  });
  await expect(
    revalidateOrganisationImportPreview(request, previewId, unresolvedOccupantPreview.etag),
  ).resolves.toEqual({
    status: "success",
    workflow: { kind: "preview", preview: unresolvedOccupantPreview },
  });
});

describe("generated organisation transport contracts", () => {
  const file = new File(["{}"], "organisation.json", { type: "application/json" });
  const addedDraft = {
    ...draftPayload,
    future: true,
    etag: 'W/"body-only"',
    issues: [{ ...issue, future: true }],
    teamColourConflicts: [
      { ...draft.teamColourConflicts[0], currentColour: "#ABCDEF", future: true },
    ],
    teamColourDecisions: [{ ...decision, importedColour: "#ABCDEF", future: true }],
  };
  const expectedDraft = {
    ...draft,
    teamColourConflicts: [{ ...draft.teamColourConflicts[0], currentColour: "#ABCDEF" }],
    teamColourDecisions: [{ ...decision, importedColour: "#ABCDEF" }],
  };

  it("accepts additive draft fields and generated-valid colours across draft mutations", async () => {
    const envelope = { kind: "draft", future: true, draft: addedDraft };
    const request = vi
      .fn<ApiRequest>()
      .mockResolvedValueOnce(response(envelope, 201, { ETag: draftEtag }))
      .mockResolvedValueOnce(response(envelope, 200, { ETag: draftEtag }))
      .mockResolvedValueOnce(response(envelope, 201, { ETag: draftEtag }));
    await expect(createOrganisationImportDraft(request, file, "ERROR")).resolves.toEqual({
      status: "success",
      draft: expectedDraft,
    });
    await expect(
      updateOrganisationImportResolutions(request, draftId, draftEtag, "SKIP", [decision]),
    ).resolves.toEqual({ status: "success", draft: expectedDraft });
    await expect(
      returnOrganisationPreviewToDraft(request, previewId, previewEtag),
    ).resolves.toEqual({ status: "success", draft: expectedDraft });
  });

  it("recovers an additive invalid-draft error using the HTTP ETag", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(
      response(
        {
          status: 422,
          code: "IMPORT_DRAFT_INVALID",
          message: "Resolve draft",
          path: "/api/imports/organisation/drafts",
          future: true,
          workflow: { kind: "draft", draft: addedDraft, future: true },
        },
        422,
        { ETag: draftEtag },
      ),
    );
    await expect(generateOrganisationImportPreview(request, draftId, draftEtag)).resolves.toEqual({
      status: "draft-invalid",
      draft: expectedDraft,
    });
  });

  it("accepts additive preview and receipt fields with server-authoritative totals and confirmability", async () => {
    const serverPreview = {
      ...previewPayload,
      valid: false,
      stale: true,
      confirmed: true,
      confirmable: true,
      summary: {
        ...preview.summary,
        declaredPeople: 99,
        newTeams: 87,
        declaredPositions: 43,
        createdPositions: 27,
        occupancyChanges: 91,
        vacantPositions: 83,
      },
    };
    const envelope = {
      kind: "preview",
      future: true,
      preview: {
        ...serverPreview,
        future: true,
        summary: { ...serverPreview.summary, future: true },
        catalogues: {
          ...preview.catalogues,
          future: true,
          newTeams: [{ ...catalogueRow, future: true }],
        },
        people: [
          {
            ...preview.people[0],
            future: true,
            values: { ...preview.people[0].values, future: true },
          },
        ],
        positions: [
          { ...positionRow, future: true, after: { ...positionRow.after, future: true } },
        ],
      },
    };
    const request = vi
      .fn<ApiRequest>()
      .mockResolvedValueOnce(response(envelope, 200, { ETag: previewEtag }))
      .mockResolvedValueOnce(response(envelope, 201, { ETag: previewEtag }))
      .mockResolvedValueOnce(response(envelope, 201, { ETag: previewEtag }))
      .mockResolvedValueOnce(
        response({
          ...confirmation,
          future: true,
          summary: { ...confirmation.summary, future: true },
        }),
      );
    const expected = { ...serverPreview, etag: previewEtag };
    await expect(loadOrganisationImportWorkflow(request)).resolves.toEqual({
      status: "success",
      workflow: { kind: "preview", preview: expected },
    });
    await expect(generateOrganisationImportPreview(request, draftId, draftEtag)).resolves.toEqual({
      status: "success",
      preview: expected,
    });
    await expect(
      revalidateOrganisationImportPreview(request, previewId, previewEtag),
    ).resolves.toEqual({ status: "success", workflow: { kind: "preview", preview: expected } });
    await expect(
      confirmOrganisationImportPreview(request, previewId, previewEtag, key),
    ).resolves.toEqual({
      status: "success",
      result: { previewId, organisationRevision: 2, ...confirmation.summary },
    });
  });

  it.each([
    ["vacancy classification", { ...positionRow, after: { ...positionRow.after, vacant: true } }],
    [
      "nullable occupant name",
      { ...positionRow, after: { ...positionRow.after, occupantName: null } },
    ],
    ["nullable role", { ...positionRow, after: { ...positionRow.after, jobRole: null } }],
    ["create with baseline", { ...positionRow, before: positionRow.after }],
    ["update without baseline", { ...positionRow, action: "UPDATE" }],
    ["null proposed values", { ...positionRow, after: null }],
    ["occupancy change classification", { ...positionRow, occupancyChanged: false }],
    ["source order", { ...positionRow, sourceIndex: 2 }],
    ["source location", { ...positionRow, location: "/positions/7" }],
    [
      "different before identity",
      { ...positionRow, before: { ...positionRow.after, id: draftId } },
    ],
    [
      "no-change classification",
      { ...positionRow, action: "NO_CHANGES", before: { ...positionRow.after, team: null } },
    ],
    ["invalid row without issues", { ...positionRow, action: "INVALID", issues: [] }],
    [
      "redacted occupant",
      { ...positionRow, after: { ...positionRow.after, occupantName: null, occupantEmail: null } },
    ],
  ])("preserves server-owned %s", async (_label, row) => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(
      response({ kind: "preview", preview: { ...previewPayload, positions: [row] } }, 200, {
        ETag: previewEtag,
      }),
    );
    await expect(loadOrganisationImportWorkflow(request)).resolves.toMatchObject({
      status: "success",
      workflow: { kind: "preview", preview: { positions: [row] } },
    });
  });

  it.each([
    ["unknown strategy", { ...draftPayload, existingEmailStrategy: "MERGE" }],
    ["wrong revision type", { ...draftPayload, capturedOrganisationRevision: "1" }],
    ["missing required field", { ...draftPayload, resolutionsComplete: undefined }],
    ["unknown issue enum", { ...draftPayload, issues: [{ ...issue, code: "PRIVATE" }] }],
    [
      "unknown colour resolution",
      { ...draftPayload, teamColourDecisions: [{ ...decision, resolution: "MERGE" }] },
    ],
    [
      "malformed colour",
      {
        ...draftPayload,
        teamColourConflicts: [{ ...draft.teamColourConflicts[0], currentColour: "red" }],
      },
    ],
  ])("fails safely for draft %s", async (_label, invalidDraft) => {
    const request = vi
      .fn<ApiRequest>()
      .mockResolvedValue(
        response({ kind: "draft", draft: invalidDraft }, 201, { ETag: draftEtag }),
      );
    await expect(createOrganisationImportDraft(request, file, "ERROR")).resolves.toEqual({
      status: "indeterminate",
    });
  });

  it.each([undefined, 'W/"weak"', "unquoted"])(
    "rejects malformed response ETag %s",
    async (etag) => {
      const headers: HeadersInit = etag === undefined ? {} : { ETag: etag };
      await expect(
        loadOrganisationImportWorkflow(
          vi.fn<ApiRequest>().mockResolvedValue(response(draftEnvelope, 200, headers)),
        ),
      ).resolves.toEqual({ status: "failure" });
      await expect(
        generateOrganisationImportPreview(
          vi.fn<ApiRequest>().mockResolvedValue(response(previewEnvelope, 201, headers)),
          draftId,
          draftEtag,
        ),
      ).resolves.toEqual({ status: "indeterminate" });
      await expect(
        generateOrganisationImportPreview(
          vi.fn<ApiRequest>().mockResolvedValue(
            response(
              {
                status: 422,
                code: "IMPORT_DRAFT_INVALID",
                message: "Resolve",
                path: "/api/x",
                workflow: draftEnvelope,
              },
              422,
              headers,
            ),
          ),
          draftId,
          draftEtag,
        ),
      ).resolves.toEqual({ status: "indeterminate" });
    },
  );
});

describe("malformed generated preview contracts", () => {
  it.each([
    [
      "wrong person value type",
      {
        ...previewPayload,
        people: [{ ...preview.people[0], values: { ...preview.people[0].values, fullName: 1 } }],
      },
    ],
    [
      "negative person source index",
      { ...previewPayload, people: [{ ...preview.people[0], sourceIndex: -1 }] },
    ],
    [
      "unknown overwrite field",
      { ...previewPayload, people: [{ ...preview.people[0], overwriteFields: ["TEAM"] }] },
    ],
    [
      "unknown person action",
      { ...previewPayload, people: [{ ...preview.people[0], action: "PATCH" }] },
    ],
    [
      "unknown catalogue action",
      {
        ...previewPayload,
        catalogues: { ...preview.catalogues, newTeams: [{ ...catalogueRow, action: "PATCH" }] },
      },
    ],
    [
      "malformed colour",
      {
        ...previewPayload,
        catalogues: { ...preview.catalogues, newTeams: [{ ...catalogueRow, colour: "red" }] },
      },
    ],
    ["missing positions", { ...previewPayload, positions: undefined }],
    ["wrong positions type", { ...previewPayload, positions: {} }],
    [
      "unknown nested issue",
      {
        ...previewPayload,
        positions: [{ ...positionRow, issues: [{ ...issue, code: "PRIVATE" }] }],
      },
    ],
  ])("fails safely for %s", async (_label, value) => {
    await expect(
      loadOrganisationImportWorkflow(
        vi
          .fn<ApiRequest>()
          .mockResolvedValue(
            response({ kind: "preview", preview: value }, 200, { ETag: previewEtag }),
          ),
      ),
    ).resolves.toEqual({ status: "failure" });
  });

  it.each([
    ["malformed id", { ...positionRow, after: { ...positionRow.after, id: "human-name" } }],
    ["null id", { ...positionRow, after: { ...positionRow.after, id: null } }],
    [
      "malformed manager id",
      { ...positionRow, after: { ...positionRow.after, managerPositionId: 1 } },
    ],
    [
      "malformed occupant email",
      { ...positionRow, after: { ...positionRow.after, occupantEmail: 42 } },
    ],
    ["unknown action", { ...positionRow, action: "DELETE" }],
    ["wrong occupancy type", { ...positionRow, occupancyChanged: "true" }],
    ["negative source index", { ...positionRow, sourceIndex: -1 }],
  ])("fails safely for position %s", async (_label, row) => {
    await expect(
      loadOrganisationImportWorkflow(
        vi.fn<ApiRequest>().mockResolvedValue(
          response({ kind: "preview", preview: { ...previewPayload, positions: [row] } }, 200, {
            ETag: previewEtag,
          }),
        ),
      ),
    ).resolves.toEqual({ status: "failure" });
  });

  it("requires each position row and nullable value field", async () => {
    for (const field of Object.keys(positionRow)) {
      const row = { ...positionRow, [field]: undefined };
      await expect(
        loadOrganisationImportWorkflow(
          vi.fn<ApiRequest>().mockResolvedValue(
            response({ kind: "preview", preview: { ...previewPayload, positions: [row] } }, 200, {
              ETag: previewEtag,
            }),
          ),
        ),
      ).resolves.toEqual({ status: "failure" });
    }
    for (const field of Object.keys(positionRow.after!)) {
      const row = { ...positionRow, after: { ...positionRow.after, [field]: undefined } };
      await expect(
        loadOrganisationImportWorkflow(
          vi.fn<ApiRequest>().mockResolvedValue(
            response({ kind: "preview", preview: { ...previewPayload, positions: [row] } }, 200, {
              ETag: previewEtag,
            }),
          ),
        ),
      ).resolves.toEqual({ status: "failure" });
    }
  });

  it.each([
    "declaredPositions",
    "createdPositions",
    "updatedPositions",
    "noChangePositions",
    "invalidPositions",
    "occupancyChanges",
    "vacantPositions",
  ])("requires a non-negative integer preview %s", async (field) => {
    for (const value of [undefined, -1, 1.5, "1"]) {
      const payload = { ...previewPayload, summary: { ...preview.summary, [field]: value } };
      await expect(
        loadOrganisationImportWorkflow(
          vi
            .fn<ApiRequest>()
            .mockResolvedValue(
              response({ kind: "preview", preview: payload }, 200, { ETag: previewEtag }),
            ),
        ),
      ).resolves.toEqual({ status: "failure" });
    }
  });

  it.each(["createdPositions", "updatedPositions", "vacantPositions"])(
    "requires a non-negative integer receipt %s",
    async (field) => {
      for (const value of [undefined, -1, 1.5, "1"]) {
        const payload = { ...confirmation, summary: { ...confirmation.summary, [field]: value } };
        await expect(
          confirmOrganisationImportPreview(
            vi.fn<ApiRequest>().mockResolvedValue(response(payload)),
            previewId,
            previewEtag,
            key,
          ),
        ).resolves.toEqual({ status: "failure", indeterminate: true });
      }
    },
  );
});
