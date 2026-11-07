import { describe, expect, it } from "vitest";

import {
  decodeOrganisationImportConfirmationResult,
  decodeOrganisationImportDraft,
  decodeOrganisationImportPreview,
  decodeOrganisationImportWorkflow,
} from "./model";
import { catalogueRow, draft, draftEtag, issue, preview, previewId } from "./fixtures";

describe("organisation import models", () => {
  it("decodes exact draft, preview, workflow, and confirmation contracts", () => {
    const confirmation = { previewId, createdPeople: 1, updatedPeople: 0, createdTeams: 1, recolouredTeams: 0, createdJobRoles: 0, organisationRevision: 2 };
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
    expect(decodeOrganisationImportConfirmationResult({ previewId, createdPeople: -1, updatedPeople: 0, createdTeams: 0, recolouredTeams: 0, createdJobRoles: 0, organisationRevision: 1 })).toBeNull();
  });
});
