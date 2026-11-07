export type OrganisationExistingEmailStrategy = "ERROR" | "SKIP" | "REPLACE";
export type TeamColourResolution = "KEEP_CURRENT" | "USE_IMPORTED";
export type OrganisationImportIssueCode =
  | "FILE_TOO_LARGE" | "INVALID_UTF8" | "MALFORMED_JSON" | "DUPLICATE_OBJECT_KEY" | "NON_OBJECT_ROOT"
  | "MISSING_ORG_VERSION" | "UNSUPPORTED_VERSION" | "MISSING_TOP_LEVEL_ARRAY" | "UNKNOWN_PROPERTY" | "WRONG_JSON_TYPE"
  | "TOO_MANY_ENTRIES" | "REQUIRED_VALUE" | "BLANK_VALUE" | "VALUE_TOO_LONG" | "INVALID_EMAIL" | "INVALID_COLOUR"
  | "DUPLICATE_TEAM_NAME" | "DUPLICATE_JOB_ROLE_NAME" | "DUPLICATE_PERSON_EMAIL" | "TEAM_NOT_FOUND" | "JOB_ROLE_NOT_FOUND"
  | "EMAIL_ALREADY_EXISTS" | "MANAGER_NOT_FOUND" | "SELF_MANAGER" | "REPORTING_CYCLE" | "SELF_ADMIN_CHANGE_NOT_ALLOWED"
  | "ADMINISTRATOR_REQUIRED" | "TEAM_COLOUR_RESOLUTION_REQUIRED";
export type OrganisationPersonAction = "CREATE" | "REPLACE" | "NO_CHANGES" | "SKIP" | "INVALID";
export type CatalogueAction = "CREATE" | "REUSE" | "UPDATE" | "CONFLICT" | "INVALID";
export type OverwriteField = "FULL_NAME" | "TEAM" | "JOB_ROLE" | "MANAGER" | "SUPPLIER" | "ADMINISTRATOR";
export type OrganisationImportIssue = { code: OrganisationImportIssueCode; location: string | null; message: string };
export type TeamColourConflict = { teamName: string; currentColour: string; importedColour: string };
export type TeamColourDecision = TeamColourConflict & { resolution: TeamColourResolution };
export type OrganisationImportDraft = { id: string; etag: string; existingEmailStrategy: OrganisationExistingEmailStrategy; capturedOrganisationRevision: number; issues: OrganisationImportIssue[]; teamColourConflicts: TeamColourConflict[]; teamColourDecisions: TeamColourDecision[]; resolutionsComplete: boolean };
export type CatalogueRow = { sourceIndex: number; location: string; action: CatalogueAction; name: string | null; colour: string | null; currentColour: string | null; issues: OrganisationImportIssue[] };
export type PersonRow = { sourceIndex: number; location: string; action: OrganisationPersonAction; values: { fullName: string | null; email: string | null; jobRole: string | null; team: string | null; managerEmail: string | null; supplierName: string | null; administrator: boolean | null }; overwriteFields: OverwriteField[]; issues: OrganisationImportIssue[] };
export type OrganisationImportPreview = { id: string; etag: string; valid: boolean; stale: boolean; confirmable: boolean; confirmed: boolean; revalidatable: boolean; capturedOrganisationRevision: number; currentOrganisationRevision: number; issues: OrganisationImportIssue[]; catalogues: { newTeams: CatalogueRow[]; recolouredTeams: CatalogueRow[]; reusedTeams: CatalogueRow[]; newJobRoles: CatalogueRow[]; reusedJobRoles: CatalogueRow[] }; people: PersonRow[]; summary: { declaredPeople: number; declaredTeams: number; declaredJobRoles: number; createdPeople: number; replacedPeople: number; noChangePeople: number; skippedPeople: number; invalidPeople: number; newTeams: number; recolouredTeams: number; reusedTeams: number; newJobRoles: number; reusedJobRoles: number; proposedAdministratorCount: number } };
export type OrganisationImportConfirmationResult = { previewId: string; createdPeople: number; updatedPeople: number; createdTeams: number; recolouredTeams: number; createdJobRoles: number; organisationRevision: number };
export type OrganisationImportWorkflow = { kind: "empty" } | { kind: "draft"; draft: OrganisationImportDraft } | { kind: "preview"; preview: OrganisationImportPreview };

const strategies = ["ERROR", "SKIP", "REPLACE"] as const;
const resolutions = ["KEEP_CURRENT", "USE_IMPORTED"] as const;
const issueCodes = ["FILE_TOO_LARGE", "INVALID_UTF8", "MALFORMED_JSON", "DUPLICATE_OBJECT_KEY", "NON_OBJECT_ROOT", "MISSING_ORG_VERSION", "UNSUPPORTED_VERSION", "MISSING_TOP_LEVEL_ARRAY", "UNKNOWN_PROPERTY", "WRONG_JSON_TYPE", "TOO_MANY_ENTRIES", "REQUIRED_VALUE", "BLANK_VALUE", "VALUE_TOO_LONG", "INVALID_EMAIL", "INVALID_COLOUR", "DUPLICATE_TEAM_NAME", "DUPLICATE_JOB_ROLE_NAME", "DUPLICATE_PERSON_EMAIL", "TEAM_NOT_FOUND", "JOB_ROLE_NOT_FOUND", "EMAIL_ALREADY_EXISTS", "MANAGER_NOT_FOUND", "SELF_MANAGER", "REPORTING_CYCLE", "SELF_ADMIN_CHANGE_NOT_ALLOWED", "ADMINISTRATOR_REQUIRED", "TEAM_COLOUR_RESOLUTION_REQUIRED"] as const;
const catalogueActions = ["CREATE", "REUSE", "UPDATE", "CONFLICT", "INVALID"] as const;
const personActions = ["CREATE", "REPLACE", "NO_CHANGES", "SKIP", "INVALID"] as const;
const overwriteFields = ["FULL_NAME", "TEAM", "JOB_ROLE", "MANAGER", "SUPPLIER", "ADMINISTRATOR"] as const;
const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/;
const canonicalColour = /^#[0-9a-f]{6}$/;

function record(value: unknown, keys: readonly string[]): value is Record<string, unknown> { return typeof value === "object" && value !== null && !Array.isArray(value) && Object.keys(value).length === keys.length && keys.every((key) => key in value); }
function enumeration<T extends string>(value: unknown, values: readonly T[]): value is T { return typeof value === "string" && values.includes(value as T); }
function nullableString(value: unknown): value is string | null { return value === null || typeof value === "string"; }
function colour(value: unknown): value is string { return typeof value === "string" && canonicalColour.test(value); }
function nullableColour(value: unknown): value is string | null { return value === null || colour(value); }
function nonNegative(value: unknown): value is number { return typeof value === "number" && Number.isSafeInteger(value) && value >= 0; }
function array<T>(value: unknown, decoder: (entry: unknown) => T | null): T[] | null { if (!Array.isArray(value)) return null; const decoded = value.map(decoder); return decoded.every((entry): entry is T => entry !== null) ? decoded : null; }
export function isStrongEtag(value: unknown): value is string {
  if (typeof value !== "string" || value.length < 3 || value[0] !== '"' || value.at(-1) !== '"') return false;
  return [...value.slice(1, -1)].every((character) => {
    const code = character.charCodeAt(0);
    return code > 0x20 && code < 0x7f && character !== '"';
  });
}
function validId(value: unknown): value is string { return typeof value === "string" && uuid.test(value); }

export function decodeOrganisationImportIssue(value: unknown): OrganisationImportIssue | null {
  return record(value, ["code", "location", "message"]) && enumeration(value.code, issueCodes) && nullableString(value.location) && typeof value.message === "string" ? { code: value.code, location: value.location, message: value.message } : null;
}
function conflict(value: unknown): TeamColourConflict | null { return record(value, ["teamName", "currentColour", "importedColour"]) && typeof value.teamName === "string" && colour(value.currentColour) && colour(value.importedColour) ? { teamName: value.teamName, currentColour: value.currentColour, importedColour: value.importedColour } : null; }
function decision(value: unknown): TeamColourDecision | null { return record(value, ["teamName", "currentColour", "importedColour", "resolution"]) && enumeration(value.resolution, resolutions) ? (() => { const decoded = conflict({ teamName: value.teamName, currentColour: value.currentColour, importedColour: value.importedColour }); return decoded ? { ...decoded, resolution: value.resolution } : null; })() : null; }

export function decodeOrganisationImportDraft(value: unknown): OrganisationImportDraft | null {
  if (!record(value, ["id", "etag", "existingEmailStrategy", "capturedOrganisationRevision", "issues", "teamColourConflicts", "teamColourDecisions", "resolutionsComplete"]) || !validId(value.id) || !isStrongEtag(value.etag) || !enumeration(value.existingEmailStrategy, strategies) || !nonNegative(value.capturedOrganisationRevision) || typeof value.resolutionsComplete !== "boolean") return null;
  const issues = array(value.issues, decodeOrganisationImportIssue), teamColourConflicts = array(value.teamColourConflicts, conflict), teamColourDecisions = array(value.teamColourDecisions, decision);
  return issues && teamColourConflicts && teamColourDecisions ? { id: value.id, etag: value.etag, existingEmailStrategy: value.existingEmailStrategy, capturedOrganisationRevision: value.capturedOrganisationRevision, issues, teamColourConflicts, teamColourDecisions, resolutionsComplete: value.resolutionsComplete } : null;
}
function catalogue(value: unknown): CatalogueRow | null { if (!record(value, ["sourceIndex", "location", "action", "name", "colour", "currentColour", "issues"]) || !nonNegative(value.sourceIndex) || typeof value.location !== "string" || !enumeration(value.action, catalogueActions) || !nullableString(value.name) || !nullableColour(value.colour) || !nullableColour(value.currentColour)) return null; const issues = array(value.issues, decodeOrganisationImportIssue); return issues ? { sourceIndex: value.sourceIndex, location: value.location, action: value.action, name: value.name, colour: value.colour, currentColour: value.currentColour, issues } : null; }
function person(value: unknown): PersonRow | null { if (!record(value, ["sourceIndex", "location", "action", "values", "overwriteFields", "issues"]) || !nonNegative(value.sourceIndex) || typeof value.location !== "string" || !enumeration(value.action, personActions) || !record(value.values, ["fullName", "email", "jobRole", "team", "managerEmail", "supplierName", "administrator"]) || !nullableString(value.values.fullName) || !nullableString(value.values.email) || !nullableString(value.values.jobRole) || !nullableString(value.values.team) || !nullableString(value.values.managerEmail) || !nullableString(value.values.supplierName) || !(value.values.administrator === null || typeof value.values.administrator === "boolean")) return null; const fields = array(value.overwriteFields, (field) => enumeration(field, overwriteFields) ? field : null), issues = array(value.issues, decodeOrganisationImportIssue); return fields && issues ? { sourceIndex: value.sourceIndex, location: value.location, action: value.action, values: value.values as PersonRow["values"], overwriteFields: fields, issues } : null; }

export function decodeOrganisationImportPreview(value: unknown): OrganisationImportPreview | null {
  const previewKeys = ["id", "etag", "valid", "stale", "confirmable", "confirmed", "revalidatable", "capturedOrganisationRevision", "currentOrganisationRevision", "issues", "catalogues", "people", "summary"];
  if (!record(value, previewKeys) || !validId(value.id) || !isStrongEtag(value.etag) || typeof value.valid !== "boolean" || typeof value.stale !== "boolean" || typeof value.confirmable !== "boolean" || typeof value.confirmed !== "boolean" || typeof value.revalidatable !== "boolean" || !nonNegative(value.capturedOrganisationRevision) || !nonNegative(value.currentOrganisationRevision) || !record(value.catalogues, ["newTeams", "recolouredTeams", "reusedTeams", "newJobRoles", "reusedJobRoles"]) || !record(value.summary, ["declaredPeople", "declaredTeams", "declaredJobRoles", "createdPeople", "replacedPeople", "noChangePeople", "skippedPeople", "invalidPeople", "newTeams", "recolouredTeams", "reusedTeams", "newJobRoles", "reusedJobRoles", "proposedAdministratorCount"])) return null;
  const issues = array(value.issues, decodeOrganisationImportIssue), people = array(value.people, person), newTeams = array(value.catalogues.newTeams, catalogue), recolouredTeams = array(value.catalogues.recolouredTeams, catalogue), reusedTeams = array(value.catalogues.reusedTeams, catalogue), newJobRoles = array(value.catalogues.newJobRoles, catalogue), reusedJobRoles = array(value.catalogues.reusedJobRoles, catalogue);
  if (!issues || !people || !newTeams || !recolouredTeams || !reusedTeams || !newJobRoles || !reusedJobRoles || !Object.values(value.summary).every(nonNegative)) return null;
  return { id: value.id, etag: value.etag, valid: value.valid, stale: value.stale, confirmable: value.confirmable, confirmed: value.confirmed, revalidatable: value.revalidatable, capturedOrganisationRevision: value.capturedOrganisationRevision, currentOrganisationRevision: value.currentOrganisationRevision, issues, catalogues: { newTeams, recolouredTeams, reusedTeams, newJobRoles, reusedJobRoles }, people, summary: value.summary as OrganisationImportPreview["summary"] };
}
export function decodeOrganisationImportWorkflow(value: unknown): Exclude<OrganisationImportWorkflow, { kind: "empty" }> | null { if (!record(value, ["kind", "draft"]) && !record(value, ["kind", "preview"])) return null; if (value.kind === "DRAFT" && "draft" in value) { const draft = decodeOrganisationImportDraft(value.draft); return draft ? { kind: "draft", draft } : null; } if (value.kind === "PREVIEW" && "preview" in value) { const preview = decodeOrganisationImportPreview(value.preview); return preview ? { kind: "preview", preview } : null; } return null; }
export function decodeOrganisationImportConfirmationResult(value: unknown): OrganisationImportConfirmationResult | null { const keys = ["previewId", "createdPeople", "updatedPeople", "createdTeams", "recolouredTeams", "createdJobRoles", "organisationRevision"]; return record(value, keys) && validId(value.previewId) && keys.slice(1).every((key) => nonNegative(value[key])) ? value as OrganisationImportConfirmationResult : null; }
