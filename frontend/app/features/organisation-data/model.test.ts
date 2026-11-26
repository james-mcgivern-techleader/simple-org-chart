import { describe, expect, it } from "vitest";

import {
  decodeOrganisationImportConfirmationResult,
  decodeOrganisationImportDraft,
  decodeOrganisationImportPreview,
  decodeOrganisationImportWorkflow,
} from "./model";
import { catalogueRow, draft, draftEtag, issue, preview, previewId, positionRow, positionId, unresolvedOccupantPreview } from "./fixtures";

describe("organisation import models", () => {
  it("decodes exact draft, preview, workflow, and confirmation contracts", () => {
    const confirmation = { previewId, createdPeople: 1, updatedPeople: 0, createdTeams: 1, recolouredTeams: 0, createdJobRoles: 0, createdPositions: 2, updatedPositions: 3, vacantPositions: 4, organisationRevision: 2 };
    expect(decodeOrganisationImportDraft(draft)).toEqual(draft);
    expect(decodeOrganisationImportPreview(preview)).toEqual(preview);
    expect(decodeOrganisationImportWorkflow({ kind: "DRAFT", draft })).toEqual({ kind: "draft", draft });
    expect(decodeOrganisationImportWorkflow({ kind: "PREVIEW", preview })).toEqual({ kind: "preview", preview });
    expect(decodeOrganisationImportConfirmationResult(confirmation)).toEqual(confirmation);
  });

  it.each([
    ["unknown enum", { ...draft, existingEmailStrategy: "MERGE" }],
    ["body weak etag", { ...draft, etag: `W/${draftEtag}` }],
    ["negative revision", { ...draft, capturedOrganisationRevision: -1 }],
    ["unknown issue code", { ...draft, issues: [{ ...issue, code: "PRIVATE" }] }],
    ["extra contract field", { ...draft, future: true }],
  ])("rejects malformed %s", (_label, value) => {
    expect(decodeOrganisationImportDraft(value)).toBeNull();
  });

  it.each([
    ["malformed nullable value", { ...preview, people: [{ ...preview.people[0], values: { ...preview.people[0].values, team: 1 } }] }],
    ["negative zero-based source index", { ...preview, people: [{ ...preview.people[0], sourceIndex: -1 }] }],
    ["unknown catalogue action", { ...preview, catalogues: { ...preview.catalogues, newTeams: [{ ...catalogueRow, action: "PATCH" }] } }],
    ["extra preview contract field", { ...preview, future: true }],
  ])("rejects malformed preview with %s", (_label, value) => {
    expect(decodeOrganisationImportPreview(value)).toBeNull();
  });

  it.each(["#ABCDEF", "#abc", "red", "var(--unsafe)", "url(javascript:alert(1))"])(
    "rejects non-canonical colour values", (colour) => {
      expect(decodeOrganisationImportDraft({ ...draft, teamColourConflicts: [{
        ...draft.teamColourConflicts[0], currentColour: colour,
      }] })).toBeNull();
      expect(decodeOrganisationImportPreview({ ...preview, catalogues: {
        ...preview.catalogues, newTeams: [{ ...catalogueRow, colour }],
      } })).toBeNull();
    },
  );

  it("accepts normalized hexadecimal colours in conflicts and catalogue rows", () => {
    expect(decodeOrganisationImportDraft(draft)).toEqual(draft);
    expect(decodeOrganisationImportPreview(preview)).toEqual(preview);
  });

  it("rejects malformed preview, workflow discriminator, and confirmation counts", () => {
    expect(decodeOrganisationImportPreview({ ...preview, summary: { ...preview.summary, invalidPeople: -1 } })).toBeNull();
    expect(decodeOrganisationImportWorkflow({ kind: "DRAFT", preview })).toBeNull();
    expect(decodeOrganisationImportWorkflow({ kind: "PREVIEW", preview, draft })).toBeNull();
    expect(decodeOrganisationImportConfirmationResult({ previewId, createdPeople: -1, updatedPeople: 0, createdTeams: 0, recolouredTeams: 0, createdJobRoles: 0, createdPositions: 2, updatedPositions: 3, vacantPositions: 4, organisationRevision: 1 })).toBeNull();
  });
});

describe("position review contract", () => {
  const decodeRow = (row: unknown) => decodeOrganisationImportPreview({ ...preview, positions: [row] });
  it("requires position rows and every position summary count", () => {
    const missingRows = { ...preview } as Record<string, unknown>;
    delete missingRows.positions;
    expect(decodeOrganisationImportPreview(missingRows)).toBeNull();
    for (const key of ["declaredPositions", "createdPositions", "updatedPositions", "noChangePositions", "invalidPositions", "occupancyChanges", "vacantPositions"]) {
      const summary = { ...preview.summary } as Record<string, unknown>;
      delete summary[key];
      expect(decodeOrganisationImportPreview({ ...preview, summary })).toBeNull();
      expect(decodeOrganisationImportPreview({ ...preview, summary: { ...preview.summary, [key]: -1 } })).toBeNull();
    }
  });
  it.each([
    ["unknown row property", { ...positionRow, secret: "private" }],
    ["unknown value property", { ...positionRow, after: { ...positionRow.after, secret: "private" } }],
    ["malformed id", { ...positionRow, after: { ...positionRow.after, id: "human-name" } }],
    ["null id", { ...positionRow, after: { ...positionRow.after, id: null } }],
    ["malformed manager id", { ...positionRow, after: { ...positionRow.after, managerPositionId: 1 } }],
    ["missing nullable property", { ...positionRow, after: { ...positionRow.after, managerPositionId: undefined } }],
    ["inconsistent vacant", { ...positionRow, after: { ...positionRow.after, vacant: true } }],
    ["missing occupant name", { ...positionRow, after: { ...positionRow.after, occupantName: null } }],
    ["malformed occupant email", { ...positionRow, after: { ...positionRow.after, occupantEmail: 42 } }],
    ["null role on valid row", { ...positionRow, after: { ...positionRow.after, jobRole: null } }],
    ["unknown action", { ...positionRow, action: "DELETE" }],
    ["create with before", { ...positionRow, before: positionRow.after }],
    ["update without before", { ...positionRow, action: "UPDATE" }],
    ["missing after", { ...positionRow, after: null }],
    ["occupancy changed mismatch", { ...positionRow, occupancyChanged: false }],
    ["source index mismatch", { ...positionRow, sourceIndex: 2 }],
    ["location mismatch", { ...positionRow, location: "/positions/1" }],
  ])("rejects %s", (_name, row) => expect(decodeRow(row)).toBeNull());
  it("accepts vacancies, updates, no-op rows and safely redacted invalid rows", () => {
    const vacant = { ...positionRow.after!, occupantEmail: null, occupantName: null, vacant: true };
    expect(decodeOrganisationImportPreview({ ...preview, positions: [{ ...positionRow, after: vacant, occupancyChanged: false }], summary: { ...preview.summary, occupancyChanges: 0 } })).not.toBeNull();
    const update = { ...positionRow, action: "UPDATE", before: vacant };
    const updated = { ...preview, positions: [update], summary: { ...preview.summary, createdPositions: 0, updatedPositions: 1 } };
    expect(decodeOrganisationImportPreview(updated)).not.toBeNull();
    expect(decodeOrganisationImportPreview({ ...updated, positions: [{ ...update, before: { ...vacant, id: previewId } }] })).toBeNull();
    const noChanges = { ...positionRow, action: "NO_CHANGES", before: positionRow.after, occupancyChanged: false };
    const unchanged = { ...preview, positions: [noChanges], summary: { ...preview.summary, createdPositions: 0, noChangePositions: 1, occupancyChanges: 0 } };
    expect(decodeOrganisationImportPreview(unchanged)).not.toBeNull();
    expect(decodeOrganisationImportPreview({ ...unchanged, positions: [{ ...noChanges, after: { ...positionRow.after, team: null } }] })).toBeNull();
    // A person-only rename does not turn a structurally unchanged position into UPDATE.
    expect(decodeOrganisationImportPreview({ ...unchanged, positions: [{ ...noChanges, after: { ...positionRow.after, occupantName: "Ada renamed" } }] })).not.toBeNull();
    const invalid = { ...preview, valid: false, confirmable: false, positions: [{ ...positionRow, action: "INVALID", before: null, after: null, occupancyChanged: false, issues: [{ code: "INVALID_POSITION_ID", location: "/positions/0/id", message: "Invalid position UUID" }] }], summary: { ...preview.summary, createdPositions: 0, invalidPositions: 1, occupancyChanges: 0 } };
    expect(decodeOrganisationImportPreview(invalid)).not.toBeNull();
    expect(decodeOrganisationImportPreview({ ...invalid, valid: true, confirmable: true })).toBeNull();
  });
  it("rejects rows/count mismatches and legacy person structure fields", () => {
    expect(decodeOrganisationImportPreview({ ...preview, summary: { ...preview.summary, declaredPositions: 2 } })).toBeNull();
    expect(decodeOrganisationImportPreview({ ...preview, summary: { ...preview.summary, occupancyChanges: 0 } })).toBeNull();
    expect(decodeOrganisationImportPreview({ ...preview, people: [{ ...preview.people[0], values: { ...preview.people[0].values, jobRole: "Engineer" } }] })).toBeNull();
    expect(decodeOrganisationImportPreview({ ...preview, people: [{ ...preview.people[0], overwriteFields: ["TEAM"] }] })).toBeNull();
    expect(decodeOrganisationImportPreview({ ...preview, positions: [{ ...positionRow, before: { ...positionRow.after, id: positionId } }] })).toBeNull();
  });
  it("requires exact durable position counts", () => {
    const receipt = { previewId, createdPeople: 0, updatedPeople: 0, createdTeams: 0, recolouredTeams: 0, createdJobRoles: 0, organisationRevision: 1, createdPositions: 2, updatedPositions: 3, vacantPositions: 4 };
    expect(decodeOrganisationImportConfirmationResult(receipt)).toEqual(receipt);
    for (const key of ["createdPositions", "updatedPositions", "vacantPositions"]) {
      const incomplete = { ...receipt } as Record<string, unknown>;
      delete incomplete[key];
      expect(decodeOrganisationImportConfirmationResult(incomplete)).toBeNull();
      expect(decodeOrganisationImportConfirmationResult({ ...receipt, [key]: 1.5 })).toBeNull();
    }
  });
});

it("rejects missing keys at both position levels, unknown nested issues, and contradictory action counts", () => {
  for (const key of Object.keys(positionRow)) {
    const row = { ...positionRow } as Record<string, unknown>;
    delete row[key];
    expect(decodeOrganisationImportPreview({ ...preview, positions: [row] })).toBeNull();
  }
  for (const key of Object.keys(positionRow.after!)) {
    const after = { ...positionRow.after } as Record<string, unknown>;
    delete after[key];
    expect(decodeOrganisationImportPreview({ ...preview, positions: [{ ...positionRow, after }] })).toBeNull();
  }
  expect(decodeOrganisationImportPreview({ ...preview, positions: [{ ...positionRow, issues: [{ ...issue, private: true }] }] })).toBeNull();
  expect(decodeOrganisationImportPreview({ ...preview, summary: { ...preview.summary, createdPositions: 0, updatedPositions: 1 } })).toBeNull();
});

describe("unresolved occupant redaction", () => {
  const row = unresolvedOccupantPreview.positions[0];
  it("accepts the backend's invalid blank-person preview with its unresolved occupant diagnostics", () => {
    expect(decodeOrganisationImportPreview(unresolvedOccupantPreview)).toEqual(unresolvedOccupantPreview);
  });
  it.each([
    ["no blocking diagnostic", { ...row, issues: [] }],
    ["unrelated diagnostic", { ...row, issues: [{ ...row.issues[0], code: "BLANK_VALUE" }] }],
    ["diagnostic for another row", { ...row, issues: [{ ...row.issues[0], location: "/positions/1" }] }],
    ["partially redacted name", { ...row, after: { ...row.after, occupantEmail: "new@example.com" } }],
    ["partially redacted email", { ...row, after: { ...row.after, occupantName: "New person" } }],
    ["empty occupant fields", { ...row, after: { ...row.after, occupantName: "", occupantEmail: "" } }],
    ["redacted baseline", { ...row, before: row.after }],
  ])("still rejects %s", (_label, invalidRow) => {
    expect(decodeOrganisationImportPreview({ ...unresolvedOccupantPreview, positions: [invalidRow] })).toBeNull();
  });
  it.each(["CREATE", "UPDATE", "NO_CHANGES"] as const)("rejects redacted occupant values for %s", (action) => {
    const before = action === "CREATE" ? null : positionRow.after;
    const after = { ...positionRow.after, occupantName: null, occupantEmail: null };
    expect(decodeOrganisationImportPreview({ ...preview, positions: [{ ...positionRow, action, before, after, occupancyChanged: before !== null, issues: [] }], summary: { ...preview.summary, createdPositions: action === "CREATE" ? 1 : 0, updatedPositions: action === "UPDATE" ? 1 : 0, noChangePositions: action === "NO_CHANGES" ? 1 : 0, occupancyChanges: before === null ? 0 : 1 } })).toBeNull();
  });
});
