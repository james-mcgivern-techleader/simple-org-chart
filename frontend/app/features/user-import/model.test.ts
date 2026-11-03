import { describe, expect, it } from "vitest";

import {
  decodeImportIssue,
  decodeUserImportConfirmationResult,
  decodeUserImportDraft,
  decodeUserImportPreview,
  decodeUserImportWorkflow,
} from "./model";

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

const draft = {
  id: draftId,
  etag: `"draft:${draftId}:3"`,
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

const preview = {
  id: previewId,
  etag: '"Abcdefghijklmnopqrstuvwxyz0123456789_-abcde"',
  firstRow: "HEADER",
  existingEmailStrategy: "REPLACE",
  mappings: { ...mappings, isAdminColumn: null, fixedIsAdmin: false },
  capturedOrganisationRevision: 7,
  currentOrganisationRevision: 7,
  valid: true,
  stale: false,
  confirmed: false,
  confirmable: true,
  revalidatable: true,
  rows: [{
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
  }],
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

describe("user import model", () => {
  it("decodes durable confirmation results", () => {
    const result = {
      previewId,
      createdUsers: 12,
      updatedUsers: 4,
      createdJobRoles: 2,
      createdTeams: 1,
      organisationRevision: 43,
    };
    expect(decodeUserImportConfirmationResult(result)).toEqual(result);
    expect(decodeUserImportConfirmationResult({ ...result, createdUsers: -1 })).toBeNull();
    expect(decodeUserImportConfirmationResult({ ...result, previewId: previewId.toUpperCase() })).toBeNull();
  });

  it("decodes headed drafts and tolerates additive object fields", () => {
    expect(decodeUserImportDraft({ ...draft, futureField: { enabled: true } })).toEqual(draft);
  });

  it("decodes positional columns and nullable draft mappings", () => {
    const positional = {
      ...draft,
      firstRow: "DATA",
      columns: [{ position: 1, header: null, token: "#{1}", samples: ["Ada"] }],
      settings: {
        mappings: Object.fromEntries(Object.keys(mappings).map((key) => [key, null])),
        existingEmailStrategy: "SKIP",
      },
      mappingSamples: {},
      clearedMappings: [],
    };
    expect(decodeUserImportDraft(positional)).toEqual(positional);
  });

  it("decodes complete previews needed by review and confirmation", () => {
    expect(decodeUserImportPreview(preview)).toEqual(preview);
  });

  it("decodes workflow discrimination without accepting partial variants", () => {
    expect(decodeUserImportWorkflow({ kind: "DRAFT", draft, preview: null })).toEqual({ kind: "draft", draft });
    expect(decodeUserImportWorkflow({ kind: "PREVIEW", draft: null, preview })).toEqual({ kind: "preview", preview });
    expect(decodeUserImportWorkflow({ kind: "DRAFT", draft: null, preview: null })).toBeNull();
    expect(decodeUserImportWorkflow({ kind: "PREVIEW", draft, preview })).toBeNull();
  });

  it("decodes structured upload and mapping issues", () => {
    expect(decodeImportIssue(issue)).toEqual(issue);
    expect(decodeImportIssue({ ...issue, recordNumber: null, field: null, sourceHeader: null, sourceColumn: null })).toEqual({
      ...issue, recordNumber: null, field: null, sourceHeader: null, sourceColumn: null,
    });
  });

  it.each([
    ["non-object", null],
    ["non-canonical UUID", { ...draft, id: draftId.toUpperCase() }],
    ["weak ETag", { ...draft, etag: `W/"draft:${draftId}:3"` }],
    ["wrong draft ETag ID", { ...draft, etag: '"draft:018f1f4e-7b2a-7c00-8000-000000000099:3"' }],
    ["unknown first-row enum", { ...draft, firstRow: "AUTO" }],
    ["invalid column", { ...draft, columns: [...draft.columns, { position: 0, header: null, token: "#{0}", samples: [] }] }],
    ["partially valid samples", { ...draft, columns: [{ ...draft.columns[0], samples: ["Ada", 7] }] }],
    ["invalid strategy", { ...draft, settings: { ...draft.settings, existingEmailStrategy: "MERGE" } }],
    ["both administrator modes", { ...draft, settings: { ...draft.settings, mappings: { ...mappings, fixedIsAdmin: true } } }],
    ["invalid mapping sample array", { ...draft, mappingSamples: { EMAIL: ["ok", 4] } }],
  ])("rejects a malformed draft with %s", (_label, value) => {
    expect(decodeUserImportDraft(value)).toBeNull();
  });

  it.each([
    ["invalid preview ETag", { ...preview, etag: "not-an-etag" }],
    ["invalid row action", { ...preview, rows: [{ ...preview.rows[0], action: "UPDATE" }] }],
    ["invalid overwrite field", { ...preview, rows: [{ ...preview.rows[0], overwriteFields: ["NAME"] }] }],
    ["invalid issue code", { ...preview, errors: [{ ...issue, code: "PRIVATE_SERVER_CODE" }] }],
    ["partially valid catalogue", { ...preview, newTeams: [...preview.newTeams, { name: "Bad", colour: "#fff", referencedRowCount: -1 }] }],
    ["invalid summary", { ...preview, summary: { ...preview.summary, totalRows: -1 } }],
  ])("rejects a malformed preview with %s", (_label, value) => {
    expect(decodeUserImportPreview(value)).toBeNull();
  });
});

