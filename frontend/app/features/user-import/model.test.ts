import { describe, expect, it } from "vitest";

import {
  decodeImportIssue,
  decodeUserImportConfirmationResult,
  decodeUserImportDraft,
  decodeUserImportPreview,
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

const { etag: draftEtag, ...draftPayload } = draft;
const { etag: previewEtag, ...previewPayload } = preview;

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
    expect(decodeUserImportConfirmationResult(wire)).toEqual(result);
    expect(decodeUserImportConfirmationResult({ ...wire, summary: { ...wire.summary, createdUsers: -1 } })).toBeNull();
    expect(decodeUserImportConfirmationResult({ ...wire, previewId: previewId.toUpperCase() })).toBeNull();
  });

  it("decodes headed drafts and rejects additive contract fields", () => {
    expect(decodeUserImportDraft(draftPayload)).toEqual(draftPayload);
    expect(decodeUserImportDraft({ ...draftPayload, futureField: { enabled: true } })).toBeNull();
  });

  it("decodes positional columns and nullable draft mappings", () => {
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
    expect(decodeUserImportDraft(positional)).toEqual(positional);
  });

  it("decodes complete previews needed by review and confirmation", () => {
    expect(decodeUserImportPreview(previewPayload)).toEqual(previewPayload);
  });

  it("decodes structured upload and mapping issues", () => {
    expect(decodeImportIssue(issue)).toEqual(issue);
    expect(decodeImportIssue({ ...issue, recordNumber: null, field: null, sourceHeader: null, sourceColumn: null })).toEqual({
      ...issue, recordNumber: null, field: null, sourceHeader: null, sourceColumn: null,
    });
  });

  it.each([
    ["non-object", null],
    ["non-canonical UUID", { ...draftPayload, id: draftId.toUpperCase() }],
    ["unexpected body ETag", { ...draftPayload, etag: draftEtag }],
    ["unknown first-row enum", { ...draftPayload, firstRow: "AUTO" }],
    ["invalid column", { ...draftPayload, columns: [...draftPayload.columns, { position: 0, header: null, token: "#{0}", samples: [] }] }],
    ["partially valid samples", { ...draftPayload, columns: [{ ...draftPayload.columns[0], samples: ["Ada", 7] }] }],
    ["invalid strategy", { ...draftPayload, settings: { ...draftPayload.settings, existingEmailStrategy: "MERGE" } }],
    ["both administrator modes", { ...draftPayload, settings: { ...draftPayload.settings, mappings: { ...mappings, fixedIsAdmin: true } } }],
    ["invalid mapping sample array", { ...draftPayload, mappingSamples: { EMAIL: ["ok", 4] } }],
  ])("rejects a malformed draft with %s", (_label, value) => {
    expect(decodeUserImportDraft(value)).toBeNull();
  });

  it.each([
    ["unexpected body ETag", { ...previewPayload, etag: previewEtag }],
    ["invalid row action", { ...previewPayload, rows: [{ ...previewPayload.rows[0], action: "UPDATE" }] }],
    ["invalid overwrite field", { ...previewPayload, rows: [{ ...previewPayload.rows[0], overwriteFields: ["NAME"] }] }],
    ["invalid issue code", { ...previewPayload, errors: [{ ...issue, code: "PRIVATE_SERVER_CODE" }] }],
    ["partially valid catalogue", { ...previewPayload, newTeams: [...previewPayload.newTeams, { name: "Bad", colour: "#fff", referencedRowCount: -1 }] }],
    ["invalid summary", { ...previewPayload, summary: { ...previewPayload.summary, totalRows: -1 } }],
  ])("rejects a malformed preview with %s", (_label, value) => {
    expect(decodeUserImportPreview(value)).toBeNull();
  });
});

