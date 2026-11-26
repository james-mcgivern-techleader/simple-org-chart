import type { CatalogueRow, OrganisationImportDraft, OrganisationImportIssue, OrganisationImportPreview, PersonRow, PositionRow, TeamColourDecision } from "./model";

export const draftId = "018f1f4e-7b2a-7c00-8000-000000000001";
export const previewId = "018f1f4e-7b2a-7c00-8000-000000000002";
export const draftEtag = '"organisation-draft:0123456789abcdef"';
export const previewEtag = '"organisation-preview:0123456789abcdef"';
export const issue: OrganisationImportIssue = { code: "INVALID_EMAIL", location: "/people/0/email", message: "Organisation JSON contains an invalid email address" };
export const decision: TeamColourDecision = { teamName: "Engineering", currentColour: "#111111", importedColour: "#222222", resolution: "USE_IMPORTED" };
export const draft: OrganisationImportDraft = { id: draftId, etag: draftEtag, existingEmailStrategy: "ERROR", capturedOrganisationRevision: 1, issues: [issue], teamColourConflicts: [{ teamName: "Engineering", currentColour: "#111111", importedColour: "#222222" }], teamColourDecisions: [decision], resolutionsComplete: true };
export const catalogueRow: CatalogueRow = { sourceIndex: 0, location: "/teams/0", action: "CREATE", name: "Engineering", colour: "#222222", currentColour: null, issues: [] };
const personRow: PersonRow = { sourceIndex: 0, location: "/people/0", action: "CREATE", values: { fullName: "Ada", email: "ada@example.com", supplierName: null, administrator: true }, overwriteFields: [], issues: [] };
export const positionId = "018f1f4e-7b2a-7c00-8000-000000000010";
export const managerPositionId = "018f1f4e-7b2a-7c00-8000-000000000011";
export const positionRow: PositionRow = { sourceIndex: 0, location: "/positions/0", action: "CREATE", before: null,
  after: { id: positionId, jobRole: "Engineer", team: "Engineering", managerPositionId,
    occupantEmail: "ada@example.com", occupantName: "Ada", vacant: false }, occupancyChanged: true, issues: [] };
export const preview: OrganisationImportPreview = { id: previewId, etag: previewEtag, valid: true, stale: false, confirmable: true, confirmed: false, revalidatable: true, capturedOrganisationRevision: 1, currentOrganisationRevision: 1, issues: [], catalogues: { newTeams: [catalogueRow], recolouredTeams: [], reusedTeams: [], newJobRoles: [], reusedJobRoles: [] }, people: [personRow], positions: [positionRow], summary: { declaredPeople: 1, declaredTeams: 1, declaredJobRoles: 1, createdPeople: 1, replacedPeople: 0, noChangePeople: 0, skippedPeople: 0, invalidPeople: 0, newTeams: 1, recolouredTeams: 0, reusedTeams: 0, newJobRoles: 0, reusedJobRoles: 0, proposedAdministratorCount: 1, declaredPositions: 1, createdPositions: 1, updatedPositions: 0, noChangePositions: 0, invalidPositions: 0, occupancyChanges: 1, vacantPositions: 4 } };
