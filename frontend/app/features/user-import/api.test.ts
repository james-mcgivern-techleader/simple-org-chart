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
    fullNameTemplate: "{Name}",
    emailTemplate: "{Email}",
    jobRoleNameTemplate: "Engineer",
    managerEmailTemplate: null,
    teamNameTemplate: null,
    supplierNameTemplate: null,
    isAdminColumn: null,
    fixedIsAdmin: false,
  },
  existingEmailStrategy: "ERROR",
};
const draft = {
  id: draftId,
  etag: draftEtag,
  firstRow: "HEADER",
  parsedRowCount: 1,
  columns: [{ position: 1, header: "Name", token: "{Name}", samples: ["Ada"] }],
  settings,
  mappingSamples: {},
  mappingErrors: [],
  clearedMappings: [],
};
const preview = {
  id: previewId,
  etag: previewEtag,
  firstRow: "HEADER",
  existingEmailStrategy: "ERROR",
  mappings: settings.mappings,
  capturedOrganisationRevision: 1,
  currentOrganisationRevision: 1,
  valid: true,
  stale: false,
  confirmed: false,
  confirmable: true,
  rows: [],
  errors: [],
  newTeams: [],
  newJobRoles: [],
  summary: {
    totalRows: 0,
    createRows: 0,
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
const { etag: _draftEtag, ...draftPayload } = draft;
const { etag: _previewEtag, ...previewPayload } = preview;
void _draftEtag;
void _previewEtag;
const draftEnvelope = { kind: "draft", draft: draftPayload };
const previewEnvelope = { kind: "preview", preview: previewPayload };
const confirmationPayload = {
  previewId,
  organisationRevision: 43,
  summary: {
    createdUsers: 12,
    updatedUsers: 4,
    createdJobRoles: 2,
    createdTeams: 1,
  },
};

function result(payload: unknown, status = 200, headers: HeadersInit = {}): ApiRequestResult {
  return {
    kind: "success",
    response: new Response(payload === undefined ? undefined : JSON.stringify(payload), {
      status,
      headers: { "Content-Type": "application/json", ...headers },
    }),
  };
}

describe("user import API", () => {
  it("loads additive draft fields and server-owned administrator mapping choices", async () => {
    const payload = {
      ...draftPayload,
      settings: { ...settings, mappings: { ...settings.mappings, isAdminColumn: "Admin" } },
    };
    const request = vi.fn<ApiRequest>().mockResolvedValue(
      result(
        {
          kind: "draft",
          extra: true,
          draft: { ...payload, etag: "ignored body metadata", futureField: true },
        },
        200,
        { ETag: draftEtag },
      ),
    );
    await expect(loadImportWorkflow(request)).resolves.toEqual({
      status: "success",
      workflow: { kind: "draft", draft: { ...payload, etag: draftEtag } },
    });
  });

  it("loads additive previews without auditing summary totals or confirmation decisions", async () => {
    const payload = {
      ...previewPayload,
      valid: false,
      stale: true,
      confirmed: true,
      confirmable: true,
      mappings: { ...settings.mappings, fixedIsAdmin: null },
      summary: { ...previewPayload.summary, totalRows: 99, invalidRows: 7 },
    };
    const request = vi.fn<ApiRequest>().mockResolvedValue(
      result(
        {
          kind: "preview",
          futureField: true,
          preview: {
            ...payload,
            futureField: true,
            summary: { ...payload.summary, futureCount: 10 },
          },
        },
        200,
        { ETag: previewEtag },
      ),
    );
    await expect(loadImportWorkflow(request)).resolves.toEqual({
      status: "success",
      workflow: { kind: "preview", preview: { ...payload, etag: previewEtag } },
    });
  });

  it("accepts additive confirmation receipt fields", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(
      result({
        ...confirmationPayload,
        futureField: true,
        summary: { ...confirmationPayload.summary, futureCount: 9 },
      }),
    );
    await expect(
      confirmImportPreview(request, previewId, previewEtag, idempotencyKey),
    ).resolves.toEqual({ status: "success", result: confirmationResult });
  });

  it.each([
    [
      "missing draft count",
      { kind: "draft", draft: { ...draftPayload, parsedRowCount: undefined } },
    ],
    ["wrong draft count", { kind: "draft", draft: { ...draftPayload, parsedRowCount: "1" } }],
    [
      "missing preview flag",
      { kind: "preview", preview: { ...previewPayload, confirmable: undefined } },
    ],
    ["wrong preview flag", { kind: "preview", preview: { ...previewPayload, valid: "true" } }],
    ["missing summary field", { kind: "preview", preview: { ...previewPayload, summary: {} } }],
    [
      "null revision",
      { kind: "preview", preview: { ...previewPayload, currentOrganisationRevision: null } },
    ],
    [
      "missing mapping",
      {
        kind: "draft",
        draft: {
          ...draftPayload,
          settings: {
            ...settings,
            mappings: { ...settings.mappings, managerEmailTemplate: undefined },
          },
        },
      },
    ],
  ])("fails workflow discovery for %s", async (_label, payload) => {
    await expect(
      loadImportWorkflow(
        vi.fn<ApiRequest>().mockResolvedValue(result(payload, 200, { ETag: draftEtag })),
      ),
    ).resolves.toEqual({ status: "failure" });
  });

  it("confirms a preview with an exact empty POST and decodes its durable result", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(result(confirmationPayload));

    await expect(
      confirmImportPreview(request, previewId, previewEtag, idempotencyKey),
    ).resolves.toEqual({ status: "success", result: confirmationResult });
    expect(request).toHaveBeenCalledWith(`/api/imports/users/previews/${previewId}/confirmations`, {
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
    [412, "IMPORT_PRECONDITION_FAILED", "stale"],
    [409, "IMPORT_PREVIEW_NOT_CONFIRMABLE", "not-confirmable"],
    [409, "IDEMPOTENCY_KEY_REUSED", "key-reused"],
  ] as const)("maps confirmation HTTP %s %s to %s", async (status, code, expected) => {
    const path = `/api/imports/users/previews/${previewId}/confirmations`;
    const request = vi
      .fn<ApiRequest>()
      .mockResolvedValue(
        result({ status, code, message: "safe", path, futureField: true }, status),
      );
    await expect(
      confirmImportPreview(request, previewId, previewEtag, idempotencyKey),
    ).resolves.toEqual({ status: expected });
  });

  it("treats malformed success, generic server failure, and network failure as confirmation failures", async () => {
    for (const request of [
      vi.fn<ApiRequest>().mockResolvedValue(
        result({
          ...confirmationPayload,
          summary: { ...confirmationPayload.summary, createdUsers: -1 },
        }),
      ),
      vi.fn<ApiRequest>().mockResolvedValue(
        result(
          {
            status: 500,
            code: "IMPORT_CONFIRMATION_FAILED",
            message: "failed",
            path: `/api/imports/users/previews/${previewId}/confirmations`,
          },
          500,
        ),
      ),
      vi.fn<ApiRequest>().mockRejectedValue(new Error("network")),
    ]) {
      await expect(
        confirmImportPreview(request, previewId, previewEtag, idempotencyKey),
      ).resolves.toEqual({ status: "failure", indeterminate: true });
    }
  });

  it("marks a well-formed non-retryable client rejection as definitive", async () => {
    const path = `/api/imports/users/previews/${previewId}/confirmations`;
    const request = vi.fn<ApiRequest>().mockResolvedValue(
      result(
        {
          status: 404,
          code: "IMPORT_PREVIEW_NOT_FOUND",
          message: "not found",
          path,
        },
        404,
      ),
    );
    await expect(
      confirmImportPreview(request, previewId, previewEtag, idempotencyKey),
    ).resolves.toEqual({ status: "failure", indeterminate: false });
  });

  it("discovers an empty, draft, or preview workflow", async () => {
    await expect(
      loadImportWorkflow(vi.fn<ApiRequest>().mockResolvedValue(result({ kind: "empty" }))),
    ).resolves.toEqual({ status: "success", workflow: { kind: "empty" } });
    await expect(
      loadImportWorkflow(
        vi.fn<ApiRequest>().mockResolvedValue(result(draftEnvelope, 200, { ETag: draftEtag })),
      ),
    ).resolves.toEqual({ status: "success", workflow: { kind: "draft", draft } });
    await expect(
      loadImportWorkflow(
        vi.fn<ApiRequest>().mockResolvedValue(result(previewEnvelope, 200, { ETag: previewEtag })),
      ),
    ).resolves.toEqual({ status: "success", workflow: { kind: "preview", preview } });
  });

  it("creates a draft with exact multipart parts and draft inheritance", async () => {
    const request = vi
      .fn<ApiRequest>()
      .mockResolvedValue(result(draftEnvelope, 201, { ETag: draftEtag }));
    const file = new File(["Name\nAda\n"], "people.csv", { type: "text/csv" });
    await expect(
      createImportDraft(request, file, "HEADER", { kind: "draft", id: draftId }),
    ).resolves.toEqual({ status: "success", draft });
    const [path, init] = request.mock.calls[0];
    expect(path).toBe("/api/imports/users/drafts");
    expect(init?.method).toBe("POST");
    expect(init?.headers).toEqual({ Accept: "application/json" });
    const body = init?.body as FormData;
    expect([...body.keys()]).toEqual(["file", "settings"]);
    expect(body.get("file")).toBe(file);
    expect(await (body.get("settings") as Blob).text()).toBe(
      JSON.stringify({ firstRow: "HEADER", inheritFromDraftId: draftId }),
    );
  });

  it("uses preview inheritance for replacement upload", async () => {
    const request = vi
      .fn<ApiRequest>()
      .mockResolvedValue(result(draftEnvelope, 201, { ETag: draftEtag }));
    await createImportDraft(request, new File(["Ada"], "people.csv"), "DATA", {
      kind: "preview",
      id: previewId,
    });
    const body = request.mock.calls[0][1]?.body as FormData;
    expect(await (body.get("settings") as Blob).text()).toBe(
      JSON.stringify({ firstRow: "DATA", inheritFromPreviewId: previewId }),
    );
  });

  it("updates complete settings with the current draft ETag", async () => {
    const updated = { ...draft, etag: `"draft:${draftId}:1"`, settings };
    const { etag: updatedEtag, ...updatedPayload } = updated;
    const request = vi
      .fn<ApiRequest>()
      .mockResolvedValue(
        result({ kind: "draft", draft: updatedPayload }, 200, { ETag: updatedEtag }),
      );
    await expect(updateImportDraftSettings(request, draftId, draftEtag, settings)).resolves.toEqual(
      { status: "success", draft: updated },
    );
    expect(request).toHaveBeenCalledWith(`/api/imports/users/drafts/${draftId}`, {
      method: "PUT",
      headers: {
        Accept: "application/json",
        "Content-Type": "application/json",
        "If-Match": draftEtag,
      },
      body: JSON.stringify(settings),
    });
  });

  it("sends workflow transitions and revalidation without a body or body content type", async () => {
    const cases = [
      [
        () => generateImportPreview,
        `/api/imports/users/drafts/${draftId}/previews`,
        draftId,
        draftEtag,
        previewEnvelope,
        previewEtag,
      ],
      [
        () => returnPreviewToDraft,
        `/api/imports/users/previews/${previewId}/drafts`,
        previewId,
        previewEtag,
        draftEnvelope,
        draftEtag,
      ],
      [
        () => revalidateImportPreview,
        `/api/imports/users/previews/${previewId}/revalidations`,
        previewId,
        previewEtag,
        previewEnvelope,
        previewEtag,
      ],
    ] as const;
    for (const [getOperation, path, id, etag, payload, responseEtag] of cases) {
      const request = vi
        .fn<ApiRequest>()
        .mockResolvedValue(result(payload, 201, { ETag: responseEtag }));
      const operation = getOperation();
      const outcome = await (operation as typeof generateImportPreview)(request, id, etag);
      expect(outcome.status).toBe("success");
      expect(request).toHaveBeenCalledWith(path, {
        method: "POST",
        headers: { Accept: "application/json", "If-Match": etag },
      });
    }
  });

  it("keeps upload rejection distinct from mapping rejection", async () => {
    const uploadIssue = {
      code: "MALFORMED_CSV",
      phase: "FILE",
      recordNumber: null,
      field: null,
      sourceHeader: null,
      sourceColumn: null,
      message: "CSV file is malformed",
    };
    const uploadRequest = vi.fn<ApiRequest>().mockResolvedValue(
      result(
        {
          status: 422,
          code: "IMPORT_DRAFT_INVALID",
          message: "User import draft is invalid",
          path: "/api/imports/users/drafts",
          issues: [{ ...uploadIssue, futureField: true }],
          futureField: true,
        },
        422,
      ),
    );
    await expect(
      createImportDraft(uploadRequest, new File(["bad"], "bad.csv"), "HEADER"),
    ).resolves.toEqual({ status: "upload-rejected", issues: [uploadIssue] });

    const mappingDraft = {
      ...draftPayload,
      mappingErrors: [
        {
          ...uploadIssue,
          code: "MISSING_MAPPING",
          phase: "MAPPING",
          field: "EMAIL",
          message: "Required import mapping is missing",
        },
      ],
    };
    const mappingRequest = vi.fn<ApiRequest>().mockResolvedValue(
      result(
        {
          status: 422,
          code: "IMPORT_DRAFT_INVALID",
          message: "User import draft is invalid",
          path: `/api/imports/users/drafts/${draftId}/previews`,
          workflow: {
            kind: "draft",
            draft: { ...mappingDraft, futureField: true },
            futureField: true,
          },
          futureField: true,
        },
        422,
        { ETag: draftEtag },
      ),
    );
    await expect(generateImportPreview(mappingRequest, draftId, draftEtag)).resolves.toMatchObject({
      status: "mapping-rejected",
      draft: { id: draftId },
    });
  });

  it("distinguishes changed and stale responses", async () => {
    await expect(
      updateImportDraftSettings(
        vi.fn<ApiRequest>().mockResolvedValue(
          result(
            {
              status: 409,
              code: "IMPORT_WORKFLOW_CHANGED",
              message: "changed",
              path: `/api/imports/users/drafts/${draftId}/settings`,
            },
            409,
          ),
        ),
        draftId,
        draftEtag,
        settings,
      ),
    ).resolves.toEqual({ status: "changed" });
    await expect(
      returnPreviewToDraft(
        vi.fn<ApiRequest>().mockResolvedValue(
          result(
            {
              status: 412,
              code: "IMPORT_PRECONDITION_FAILED",
              message: "changed",
              path: `/api/imports/users/previews/${previewId}/drafts`,
            },
            412,
          ),
        ),
        previewId,
        previewEtag,
      ),
    ).resolves.toEqual({ status: "changed" });
  });

  it.each(["anonymous", "access-denied"] as const)("passes through %s", async (kind) => {
    await expect(
      loadImportWorkflow(vi.fn<ApiRequest>().mockResolvedValue({ kind })),
    ).resolves.toEqual({ status: kind });
  });

  it("treats ambiguous mutation outcomes as indeterminate", async () => {
    for (const request of [
      vi.fn<ApiRequest>().mockRejectedValue(new Error("network")),
      vi.fn<ApiRequest>().mockResolvedValue(
        result({ kind: "draft", draft: { ...draftPayload, id: "bad" } }, 201, {
          ETag: draftEtag,
        }),
      ),
      vi.fn<ApiRequest>().mockResolvedValue(result(draftEnvelope, 201)),
      vi.fn<ApiRequest>().mockResolvedValue(result(draftEnvelope, 201, { ETag: `W/${draftEtag}` })),
    ]) {
      await expect(
        createImportDraft(request, new File(["Ada"], "people.csv"), "DATA"),
      ).resolves.toEqual({ status: "indeterminate" });
    }
  });

  it.each([
    [],
    false,
    {},
    { status: 400, code: 7, message: "bad", path: "/api/imports/users/drafts" },
  ])("treats malformed JSON error envelope %j as indeterminate", async (payload) => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(result(payload, 400));
    await expect(updateImportDraftSettings(request, draftId, draftEtag, settings)).resolves.toEqual(
      { status: "indeterminate" },
    );
  });

  it("fails workflow discovery safely on malformed JSON", async () => {
    const request = vi
      .fn<ApiRequest>()
      .mockResolvedValue({ kind: "success", response: new Response("not json") });
    await expect(loadImportWorkflow(request)).resolves.toEqual({ status: "failure" });
  });
});

async function loadDraftPayload(value: unknown) {
  const outcome = await loadImportWorkflow(
    vi
      .fn<ApiRequest>()
      .mockResolvedValue(result({ kind: "draft", draft: value }, 200, { ETag: draftEtag })),
  );
  if (outcome.status !== "success" || outcome.workflow.kind !== "draft") return null;
  const { etag, ...payload } = outcome.workflow.draft;
  void etag;
  return payload;
}

async function loadPreviewPayload(value: unknown) {
  const outcome = await loadImportWorkflow(
    vi
      .fn<ApiRequest>()
      .mockResolvedValue(result({ kind: "preview", preview: value }, 200, { ETag: previewEtag })),
  );
  if (outcome.status !== "success" || outcome.workflow.kind !== "preview") return null;
  const { etag, ...payload } = outcome.workflow.preview;
  void etag;
  return payload;
}

async function confirmPayload(value: unknown) {
  const outcome = await confirmImportPreview(
    vi.fn<ApiRequest>().mockResolvedValue(result(value)),
    previewId,
    previewEtag,
    idempotencyKey,
  );
  return outcome.status === "success" ? outcome.result : null;
}

async function uploadIssue(value: unknown) {
  const outcome = await createImportDraft(
    vi.fn<ApiRequest>().mockResolvedValue(
      result(
        {
          status: 422,
          code: "IMPORT_DRAFT_INVALID",
          message: "invalid",
          path: "/api/imports/users/drafts",
          issues: [value],
        },
        422,
      ),
    ),
    new File(["bad"], "bad.csv"),
    "HEADER",
  );
  return outcome.status === "upload-rejected" ? outcome.issues[0] : null;
}

describe("generated user import payload boundaries", () => {
  const draftId = "018f1f4e-7b2a-7c00-8000-000000000001";
  const previewId = "018f1f4e-7b2a-7c00-8000-000000000002";

  const mappings = {
    fullNameTemplate: "{Name}",
    emailTemplate: "{Email}",
    jobRoleNameTemplate: "Engineer",
    managerEmailTemplate: null,
    teamNameTemplate: null,
    supplierNameTemplate: null,
    isAdminColumn: "Admin",
    fixedIsAdmin: null,
  };

  const issue = {
    code: "INVALID_EMAIL",
    phase: "ROW",
    recordNumber: 2,
    field: "EMAIL",
    sourceHeader: "Email",
    sourceColumn: 2,
    message: "Import email value is invalid",
  };

  const draftPayload = {
    id: draftId,
    firstRow: "HEADER",
    parsedRowCount: 1,
    columns: [
      { position: 1, header: "Name", token: "{Name}", samples: ["Ada"] },
      { position: 2, header: "Email", token: "{Email}", samples: ["ada@example.com"] },
    ],
    settings: { mappings, existingEmailStrategy: "ERROR" },
    mappingSamples: { FULL_NAME: ["Ada"], EMAIL: ["ada@example.com"] },
    mappingErrors: [],
    clearedMappings: ["TEAM_NAME"],
  };

  const previewPayload = {
    id: previewId,
    firstRow: "HEADER",
    existingEmailStrategy: "REPLACE",
    mappings: { ...mappings, isAdminColumn: null, fixedIsAdmin: false },
    capturedOrganisationRevision: 7,
    currentOrganisationRevision: 7,
    valid: true,
    stale: false,
    confirmed: false,
    confirmable: true,
    rows: [
      {
        recordNumber: 2,
        action: "CREATE",
        existingUserId: null,
        values: {
          fullName: "Ada",
          email: "ada@example.com",
          managerEmail: null,
          teamName: "Platform",
          jobRoleName: "Engineer",
          supplierName: null,
          isAdmin: false,
        },
        overwriteFields: [],
        errorCodes: [],
      },
    ],
    errors: [issue],
    newTeams: [{ name: "Platform", colour: "#ffffff", referencedRowCount: 1 }],
    newJobRoles: [{ name: "Engineer", referencedRowCount: 1 }],
    summary: {
      totalRows: 1,
      createRows: 1,
      replaceRows: 0,
      skipRows: 0,
      invalidRows: 0,
      errorCount: 1,
      overwriteRows: 0,
      newTeams: 1,
      newJobRoles: 1,
      proposedAdministratorCount: 1,
    },
  };

  it("decodes durable confirmation results", async () => {
    const result = {
      previewId,
      createdUsers: 12,
      updatedUsers: 4,
      createdJobRoles: 2,
      createdTeams: 1,
      organisationRevision: 43,
    };
    const wire = {
      previewId,
      organisationRevision: 43,
      summary: {
        createdUsers: 12,
        updatedUsers: 4,
        createdJobRoles: 2,
        createdTeams: 1,
      },
    };
    await expect(
      confirmPayload({ ...wire, futureField: true, summary: { ...wire.summary, futureCount: 10 } }),
    ).resolves.toEqual(result);
    await expect(
      confirmPayload({ ...wire, summary: { ...wire.summary, createdUsers: -1 } }),
    ).resolves.toBeNull();
    await expect(confirmPayload({ ...wire, previewId: "not-a-uuid" })).resolves.toBeNull();
  });

  it("decodes headed drafts with additive contract fields", async () => {
    await expect(loadDraftPayload(draftPayload)).resolves.toEqual(draftPayload);
    await expect(
      loadDraftPayload({ ...draftPayload, futureField: { enabled: true } }),
    ).resolves.toEqual(draftPayload);
  });

  it("decodes positional columns and nullable draft mappings", async () => {
    const positional = {
      ...draftPayload,
      firstRow: "DATA",
      columns: [{ position: 1, header: null, token: "#{1}", samples: ["Ada"] }],
      settings: {
        mappings: Object.fromEntries(Object.keys(mappings).map((key) => [key, null])),
        existingEmailStrategy: "SKIP",
      },
      mappingSamples: {},
      clearedMappings: [],
    };
    await expect(loadDraftPayload(positional)).resolves.toEqual(positional);
  });

  it("decodes complete previews needed by review and confirmation", async () => {
    await expect(loadPreviewPayload(previewPayload)).resolves.toEqual(previewPayload);
  });

  it("accepts server-owned mapping choices, totals, and confirmation decisions", async () => {
    const payload = {
      ...previewPayload,
      mappings: { ...mappings, fixedIsAdmin: true },
      valid: false,
      stale: true,
      confirmed: true,
      confirmable: true,
      summary: { ...previewPayload.summary, totalRows: 99, createRows: 0, errorCount: 0 },
    };
    await expect(loadPreviewPayload({ ...payload, futureField: true })).resolves.toEqual(payload);
  });

  it("decodes structured upload and mapping issues", async () => {
    await expect(uploadIssue(issue)).resolves.toEqual(issue);
    await expect(
      uploadIssue({
        ...issue,
        recordNumber: null,
        field: null,
        sourceHeader: null,
        sourceColumn: null,
      }),
    ).resolves.toEqual({
      ...issue,
      recordNumber: null,
      field: null,
      sourceHeader: null,
      sourceColumn: null,
    });
  });

  it.each([
    ["non-object", null],
    ["invalid UUID", { ...draftPayload, id: "not-a-uuid" }],
    ["unknown first-row enum", { ...draftPayload, firstRow: "AUTO" }],
    [
      "invalid column",
      {
        ...draftPayload,
        columns: [
          ...draftPayload.columns,
          { position: 0, header: null, token: "#{0}", samples: [] },
        ],
      },
    ],
    [
      "partially valid samples",
      { ...draftPayload, columns: [{ ...draftPayload.columns[0], samples: ["Ada", 7] }] },
    ],
    [
      "invalid strategy",
      { ...draftPayload, settings: { ...draftPayload.settings, existingEmailStrategy: "MERGE" } },
    ],
    ["invalid mapping sample array", { ...draftPayload, mappingSamples: { EMAIL: ["ok", 4] } }],
  ])("rejects a malformed draft with %s", async (_label, value) => {
    await expect(loadDraftPayload(value)).resolves.toBeNull();
  });

  it.each([
    [
      "invalid row action",
      { ...previewPayload, rows: [{ ...previewPayload.rows[0], action: "UPDATE" }] },
    ],
    [
      "invalid overwrite field",
      { ...previewPayload, rows: [{ ...previewPayload.rows[0], overwriteFields: ["NAME"] }] },
    ],
    [
      "invalid issue code",
      { ...previewPayload, errors: [{ ...issue, code: "PRIVATE_SERVER_CODE" }] },
    ],
    [
      "partially valid catalogue",
      {
        ...previewPayload,
        newTeams: [
          ...previewPayload.newTeams,
          { name: "Bad", colour: "#fff", referencedRowCount: -1 },
        ],
      },
    ],
    [
      "invalid summary",
      { ...previewPayload, summary: { ...previewPayload.summary, totalRows: -1 } },
    ],
  ])("rejects a malformed preview with %s", async (_label, value) => {
    await expect(loadPreviewPayload(value)).resolves.toBeNull();
  });
});
