export type OrganisationExistingEmailStrategy = "ERROR" | "SKIP" | "REPLACE";
export type TeamColourResolution = "KEEP_CURRENT" | "USE_IMPORTED";
export type OrganisationImportIssueCode =
  | "FILE_TOO_LARGE" | "INVALID_UTF8" | "MALFORMED_JSON" | "DUPLICATE_OBJECT_KEY" | "NON_OBJECT_ROOT"
  | "MISSING_ORG_VERSION" | "UNSUPPORTED_VERSION" | "MISSING_TOP_LEVEL_ARRAY" | "UNKNOWN_PROPERTY" | "WRONG_JSON_TYPE"
  | "TOO_MANY_ENTRIES" | "REQUIRED_VALUE" | "BLANK_VALUE" | "VALUE_TOO_LONG" | "INVALID_EMAIL" | "INVALID_COLOUR"
  | "DUPLICATE_TEAM_NAME" | "DUPLICATE_JOB_ROLE_NAME" | "DUPLICATE_PERSON_EMAIL" | "TEAM_NOT_FOUND" | "JOB_ROLE_NOT_FOUND"
  | "EMAIL_ALREADY_EXISTS" | "MANAGER_NOT_FOUND" | "SELF_MANAGER" | "REPORTING_CYCLE" | "SELF_ADMIN_CHANGE_NOT_ALLOWED"
  | "INVALID_POSITION_ID" | "DUPLICATE_POSITION_ID" | "PERSON_POSITION_REQUIRED" | "DUPLICATE_OCCUPANT" | "OCCUPANT_NOT_FOUND"
  | "ADMINISTRATOR_REQUIRED" | "TEAM_COLOUR_RESOLUTION_REQUIRED";
export type OrganisationPersonAction = "CREATE" | "REPLACE" | "NO_CHANGES" | "SKIP" | "INVALID";
export type CatalogueAction = "CREATE" | "REUSE" | "UPDATE" | "CONFLICT" | "INVALID";
export type OverwriteField = "FULL_NAME" | "SUPPLIER" | "ADMINISTRATOR";
export type OrganisationImportIssue = { code: OrganisationImportIssueCode; location: string | null; message: string };
export type TeamColourConflict = { teamName: string; currentColour: string; importedColour: string };
export type TeamColourDecision = TeamColourConflict & { resolution: TeamColourResolution };
export type OrganisationImportDraft = { id: string; etag: string; existingEmailStrategy: OrganisationExistingEmailStrategy; capturedOrganisationRevision: number; issues: OrganisationImportIssue[]; teamColourConflicts: TeamColourConflict[]; teamColourDecisions: TeamColourDecision[]; resolutionsComplete: boolean };
export type CatalogueRow = { sourceIndex: number; location: string; action: CatalogueAction; name: string | null; colour: string | null; currentColour: string | null; issues: OrganisationImportIssue[] };
export type PersonRow = { sourceIndex: number; location: string; action: OrganisationPersonAction; values: { fullName: string | null; email: string | null; supplierName: string | null; administrator: boolean | null }; overwriteFields: OverwriteField[]; issues: OrganisationImportIssue[] };
export type OrganisationPositionAction = "CREATE" | "UPDATE" | "NO_CHANGES" | "INVALID";
export type PositionValues = { id: string; jobRole: string | null; team: string | null; managerPositionId: string | null; occupantEmail: string | null; occupantName: string | null; vacant: boolean };
export type PositionRow = { sourceIndex: number; location: string; action: OrganisationPositionAction; before: PositionValues | null; after: PositionValues | null; occupancyChanged: boolean; issues: OrganisationImportIssue[] };
export type OrganisationImportPreview = { id: string; etag: string; valid: boolean; stale: boolean; confirmable: boolean; confirmed: boolean; revalidatable: boolean; capturedOrganisationRevision: number; currentOrganisationRevision: number; issues: OrganisationImportIssue[]; catalogues: { newTeams: CatalogueRow[]; recolouredTeams: CatalogueRow[]; reusedTeams: CatalogueRow[]; newJobRoles: CatalogueRow[]; reusedJobRoles: CatalogueRow[] }; people: PersonRow[]; positions: PositionRow[]; summary: { declaredPeople: number; declaredTeams: number; declaredJobRoles: number; createdPeople: number; replacedPeople: number; noChangePeople: number; skippedPeople: number; invalidPeople: number; newTeams: number; recolouredTeams: number; reusedTeams: number; newJobRoles: number; reusedJobRoles: number; proposedAdministratorCount: number; declaredPositions: number; createdPositions: number; updatedPositions: number; noChangePositions: number; invalidPositions: number; occupancyChanges: number; vacantPositions: number } };
export type OrganisationImportConfirmationResult = { previewId: string; createdPeople: number; updatedPeople: number; createdTeams: number; recolouredTeams: number; createdJobRoles: number; createdPositions: number; updatedPositions: number; vacantPositions: number; organisationRevision: number };
export type OrganisationImportWorkflow = { kind: "empty" } | { kind: "draft"; draft: OrganisationImportDraft } | { kind: "preview"; preview: OrganisationImportPreview };

const strategies = ["ERROR", "SKIP", "REPLACE"] as const;
const resolutions = ["KEEP_CURRENT", "USE_IMPORTED"] as const;
const issueCodes = ["FILE_TOO_LARGE", "INVALID_UTF8", "MALFORMED_JSON", "DUPLICATE_OBJECT_KEY", "NON_OBJECT_ROOT", "MISSING_ORG_VERSION", "UNSUPPORTED_VERSION", "MISSING_TOP_LEVEL_ARRAY", "UNKNOWN_PROPERTY", "WRONG_JSON_TYPE", "TOO_MANY_ENTRIES", "REQUIRED_VALUE", "BLANK_VALUE", "VALUE_TOO_LONG", "INVALID_EMAIL", "INVALID_COLOUR", "DUPLICATE_TEAM_NAME", "DUPLICATE_JOB_ROLE_NAME", "DUPLICATE_PERSON_EMAIL", "TEAM_NOT_FOUND", "JOB_ROLE_NOT_FOUND", "EMAIL_ALREADY_EXISTS", "MANAGER_NOT_FOUND", "SELF_MANAGER", "REPORTING_CYCLE", "SELF_ADMIN_CHANGE_NOT_ALLOWED", "ADMINISTRATOR_REQUIRED", "TEAM_COLOUR_RESOLUTION_REQUIRED", "INVALID_POSITION_ID", "DUPLICATE_POSITION_ID", "PERSON_POSITION_REQUIRED", "DUPLICATE_OCCUPANT", "OCCUPANT_NOT_FOUND"] as const;
const catalogueActions = ["CREATE", "REUSE", "UPDATE", "CONFLICT", "INVALID"] as const;
const personActions = ["CREATE", "REPLACE", "NO_CHANGES", "SKIP", "INVALID"] as const;
const overwriteFields = ["FULL_NAME", "SUPPLIER", "ADMINISTRATOR"] as const;
const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/;
const canonicalColour = /^#[0-9a-f]{6}$/;

function record(value: unknown, keys: readonly string[]): value is Record<string, unknown> { return typeof value === "object" && value !== null && !Array.isArray(value) && Object.keys(value).length === keys.length && keys.every((key) => Object.hasOwn(value, key)); }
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
function person(value: unknown): PersonRow | null { if (!record(value, ["sourceIndex", "location", "action", "values", "overwriteFields", "issues"]) || !nonNegative(value.sourceIndex) || typeof value.location !== "string" || !enumeration(value.action, personActions) || !record(value.values, ["fullName", "email", "supplierName", "administrator"]) || !nullableString(value.values.fullName) || !nullableString(value.values.email) || !nullableString(value.values.supplierName) || !(value.values.administrator === null || typeof value.values.administrator === "boolean")) return null; const fields = array(value.overwriteFields, (field) => enumeration(field, overwriteFields) ? field : null), issues = array(value.issues, decodeOrganisationImportIssue); return fields && issues ? { sourceIndex: value.sourceIndex, location: value.location, action: value.action, values: value.values as PersonRow["values"], overwriteFields: fields, issues } : null; }


const positionActions = ["CREATE", "UPDATE", "NO_CHANGES", "INVALID"] as const;
function positionValues(value: unknown, allowUnresolvedOccupant = false): PositionValues | null {
  if (!record(value, ["id", "jobRole", "team", "managerPositionId", "occupantEmail", "occupantName", "vacant"])
    || !validId(value.id) || !nullableString(value.jobRole) || !nullableString(value.team)
    || !(value.managerPositionId === null || validId(value.managerPositionId))
    || !nullableString(value.occupantEmail) || !nullableString(value.occupantName) || typeof value.vacant !== "boolean") return null;
  const unresolvedOccupant = allowUnresolvedOccupant && value.occupantEmail === null && value.occupantName === null;
  if (value.vacant ? value.occupantEmail !== null || value.occupantName !== null
    : (!value.occupantEmail || !value.occupantName) && !unresolvedOccupant) return null;
  return value as PositionValues;
}
function samePosition(left: PositionValues, right: PositionValues): boolean {
  // Occupant names are person-owned; renaming a person is not a position update.
  return left.id === right.id && left.jobRole === right.jobRole && left.team === right.team
    && left.managerPositionId === right.managerPositionId && left.occupantEmail === right.occupantEmail;
}
function position(value: unknown): PositionRow | null {
  if (!record(value, ["sourceIndex", "location", "action", "before", "after", "occupancyChanged", "issues"])
    || !nonNegative(value.sourceIndex) || value.location !== `/positions/${value.sourceIndex}`
    || !enumeration(value.action, positionActions) || typeof value.occupancyChanged !== "boolean") return null;
  const issues = array(value.issues, decodeOrganisationImportIssue);
  // Invalid proposed occupants may be absent from the proposed person state. The
  // backend preserves occupied status while redacting both display fields.
  const unresolvedOccupant = value.action === "INVALID" && issues?.some((issue) =>
    issue.code === "OCCUPANT_NOT_FOUND" && issue.location === value.location) === true;
  const before = value.before === null ? null : positionValues(value.before);
  const after = value.after === null ? null : positionValues(value.after, unresolvedOccupant);
  if (!issues || (value.before !== null && before === null) || (value.after !== null && after === null)
    || (before !== null && (after === null || before.id !== after.id))) return null;
  const occupancyChanged = after !== null && (before?.occupantEmail ?? null) !== after.occupantEmail;
  if (value.occupancyChanged !== occupancyChanged) return null;
  if (value.action === "INVALID") {
    if (issues.length === 0) return null;
  } else {
    if (after === null || !after.jobRole || issues.length !== 0 || (before !== null && !before.jobRole)) return null;
    if (value.action === "CREATE" ? before !== null : before === null) return null;
    if (before !== null && (value.action === "NO_CHANGES") !== samePosition(before, after)) return null;
  }
  return { sourceIndex: value.sourceIndex, location: value.location, action: value.action, before, after,
    occupancyChanged, issues };
}

export function decodeOrganisationImportPreview(value: unknown): OrganisationImportPreview | null {
  const previewKeys = ["id", "etag", "valid", "stale", "confirmable", "confirmed", "revalidatable", "capturedOrganisationRevision", "currentOrganisationRevision", "issues", "catalogues", "people", "positions", "summary"];
  if (!record(value, previewKeys) || !validId(value.id) || !isStrongEtag(value.etag) || typeof value.valid !== "boolean" || typeof value.stale !== "boolean" || typeof value.confirmable !== "boolean" || typeof value.confirmed !== "boolean" || typeof value.revalidatable !== "boolean" || !nonNegative(value.capturedOrganisationRevision) || !nonNegative(value.currentOrganisationRevision) || !record(value.catalogues, ["newTeams", "recolouredTeams", "reusedTeams", "newJobRoles", "reusedJobRoles"]) || !record(value.summary, ["declaredPeople", "declaredTeams", "declaredJobRoles", "createdPeople", "replacedPeople", "noChangePeople", "skippedPeople", "invalidPeople", "newTeams", "recolouredTeams", "reusedTeams", "newJobRoles", "reusedJobRoles", "proposedAdministratorCount", "declaredPositions", "createdPositions", "updatedPositions", "noChangePositions", "invalidPositions", "occupancyChanges", "vacantPositions"])) return null;
  const issues = array(value.issues, decodeOrganisationImportIssue), people = array(value.people, person), positions = array(value.positions, position), newTeams = array(value.catalogues.newTeams, catalogue), recolouredTeams = array(value.catalogues.recolouredTeams, catalogue), reusedTeams = array(value.catalogues.reusedTeams, catalogue), newJobRoles = array(value.catalogues.newJobRoles, catalogue), reusedJobRoles = array(value.catalogues.reusedJobRoles, catalogue);
  if (!issues || !people || !positions || !newTeams || !recolouredTeams || !reusedTeams || !newJobRoles || !reusedJobRoles || !Object.values(value.summary).every(nonNegative)) return null;
  if (value.summary.declaredPositions !== positions.length
    || positions.some((row, index) => row.sourceIndex !== index)
    || value.summary.createdPositions !== positions.filter((row) => row.action === "CREATE").length
    || value.summary.updatedPositions !== positions.filter((row) => row.action === "UPDATE").length
    || value.summary.noChangePositions !== positions.filter((row) => row.action === "NO_CHANGES").length
    || value.summary.invalidPositions !== positions.filter((row) => row.action === "INVALID").length
    || value.summary.occupancyChanges !== positions.filter((row) => row.occupancyChanged).length
    || (value.valid && (issues.length > 0 || positions.some((row) => row.action === "INVALID")))
    || (value.confirmable && (!value.valid || value.stale || value.confirmed))) return null;
  // Vacancies count the complete final organisation, including omitted positions.
  return { id: value.id, etag: value.etag, valid: value.valid, stale: value.stale, confirmable: value.confirmable, confirmed: value.confirmed, revalidatable: value.revalidatable, capturedOrganisationRevision: value.capturedOrganisationRevision, currentOrganisationRevision: value.currentOrganisationRevision, issues, catalogues: { newTeams, recolouredTeams, reusedTeams, newJobRoles, reusedJobRoles }, people, positions, summary: value.summary as OrganisationImportPreview["summary"] };
}
export function decodeOrganisationImportWorkflow(value: unknown): Exclude<OrganisationImportWorkflow, { kind: "empty" }> | null { if (!record(value, ["kind", "draft"]) && !record(value, ["kind", "preview"])) return null; if (value.kind === "DRAFT" && "draft" in value) { const draft = decodeOrganisationImportDraft(value.draft); return draft ? { kind: "draft", draft } : null; } if (value.kind === "PREVIEW" && "preview" in value) { const preview = decodeOrganisationImportPreview(value.preview); return preview ? { kind: "preview", preview } : null; } return null; }
export function decodeOrganisationImportConfirmationResult(value: unknown): OrganisationImportConfirmationResult | null { const keys = ["previewId", "createdPeople", "updatedPeople", "createdTeams", "recolouredTeams", "createdJobRoles", "createdPositions", "updatedPositions", "vacantPositions", "organisationRevision"]; return record(value, keys) && validId(value.previewId) && keys.slice(1).every((key) => nonNegative(value[key])) ? value as OrganisationImportConfirmationResult : null; }
