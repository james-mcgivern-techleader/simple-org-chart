export type FirstRow = "HEADER" | "DATA";
export type ExistingEmailStrategy = "ERROR" | "REPLACE" | "SKIP";
export type UserImportField =
  | "FULL_NAME" | "EMAIL" | "MANAGER_EMAIL" | "TEAM_NAME"
  | "JOB_ROLE_NAME" | "SUPPLIER_NAME" | "IS_ADMIN";
export type UserImportIssuePhase = "FILE" | "MAPPING" | "ROW" | "PROPOSED_STATE";
export type UserImportIssueCode =
  | "FILE_TOO_LARGE" | "INVALID_UTF8" | "EMPTY_FILE" | "MALFORMED_CSV"
  | "TOO_MANY_ROWS" | "NO_DATA_ROWS" | "BLANK_HEADER" | "DUPLICATE_HEADER"
  | "INCONSISTENT_COLUMN_COUNT" | "MISSING_MAPPING" | "MULTIPLE_ADMINISTRATOR_MAPPINGS"
  | "INVALID_TEMPLATE" | "MAPPING_TOO_COMPLEX" | "UNKNOWN_TEMPLATE_HEADER"
  | "UNKNOWN_DIRECT_COLUMN" | "INVALID_COLUMN_REFERENCE" | "COLUMN_OUT_OF_RANGE"
  | "HEADER_REFERENCE_NOT_ALLOWED" | "REQUIRED_VALUE" | "VALUE_TOO_LONG"
  | "INVALID_EMAIL" | "INVALID_BOOLEAN" | "DUPLICATE_CSV_EMAIL"
  | "EXISTING_EMAIL_CONFLICT" | "MANAGER_NOT_FOUND" | "SELF_MANAGER"
  | "REPORTING_CYCLE" | "SELF_ADMIN_CHANGE_NOT_ALLOWED" | "ADMINISTRATOR_REQUIRED";
export type UserImportRowAction = "CREATE" | "REPLACE" | "SKIP" | "INVALID";
export type UserImportOverwriteField =
  | "FULL_NAME" | "EMAIL" | "MANAGER" | "TEAM" | "JOB_ROLE" | "SUPPLIER_NAME" | "ADMINISTRATOR";

export type UserImportMappings = {
  fullNameTemplate: string | null;
  emailTemplate: string | null;
  jobRoleNameTemplate: string | null;
  managerEmailTemplate: string | null;
  teamNameTemplate: string | null;
  supplierNameTemplate: string | null;
  isAdminColumn: string | null;
  fixedIsAdmin: boolean | null;
};

export type UserImportDraftSettings = {
  mappings: UserImportMappings;
  existingEmailStrategy: ExistingEmailStrategy;
};

export type UserImportColumn = {
  position: number;
  header: string | null;
  token: string;
  samples: string[];
};

export type UserImportIssue = {
  code: UserImportIssueCode;
  phase: UserImportIssuePhase;
  recordNumber: number | null;
  field: UserImportField | null;
  sourceHeader: string | null;
  sourceColumn: number | null;
  message: string;
};

export type UserImportDraft = {
  id: string;
  etag: string;
  firstRow: FirstRow;
  parsedRowCount: number;
  columns: UserImportColumn[];
  settings: UserImportDraftSettings;
  mappingSamples: Partial<Record<UserImportField, string[]>>;
  mappingErrors: UserImportIssue[];
  clearedMappings: UserImportField[];
};

export type UserImportPreviewRow = {
  recordNumber: number;
  action: UserImportRowAction;
  existingUserId: string | null;
  values: {
    fullName: string | null;
    email: string | null;
    managerEmail: string | null;
    teamName: string | null;
    jobRoleName: string | null;
    supplierName: string | null;
    isAdmin: boolean | null;
  };
  overwriteFields: UserImportOverwriteField[];
  errorCodes: UserImportIssueCode[];
};

export type UserImportPreview = {
  id: string;
  etag: string;
  firstRow: FirstRow;
  existingEmailStrategy: ExistingEmailStrategy;
  mappings: UserImportMappings;
  capturedOrganisationRevision: number | null;
  currentOrganisationRevision: number | null;
  valid: boolean;
  stale: boolean;
  confirmed: boolean;
  confirmable: boolean;
  revalidatable: boolean;
  rows: UserImportPreviewRow[];
  errors: UserImportIssue[];
  newTeams: Array<{ name: string; colour: string; referencedRowCount: number }>;
  newJobRoles: Array<{ name: string; referencedRowCount: number }>;
  summary: {
    totalRows: number;
    createRows: number;
    replaceRows: number;
    skipRows: number;
    invalidRows: number;
    errorCount: number;
    overwriteRows: number;
    newTeams: number;
    newJobRoles: number;
    proposedAdministratorCount: number;
  };
};

export type UserImportConfirmationResult = {
  previewId: string;
  createdUsers: number;
  updatedUsers: number;
  createdJobRoles: number;
  createdTeams: number;
  organisationRevision: number;
};

export type UserImportWorkflow =
  | { kind: "empty" }
  | { kind: "draft"; draft: UserImportDraft }
  | { kind: "preview"; preview: UserImportPreview };

const fields: UserImportField[] = ["FULL_NAME", "EMAIL", "MANAGER_EMAIL", "TEAM_NAME", "JOB_ROLE_NAME", "SUPPLIER_NAME", "IS_ADMIN"];
const issuePhases: UserImportIssuePhase[] = ["FILE", "MAPPING", "ROW", "PROPOSED_STATE"];
const issueCodes: UserImportIssueCode[] = [
  "FILE_TOO_LARGE", "INVALID_UTF8", "EMPTY_FILE", "MALFORMED_CSV", "TOO_MANY_ROWS", "NO_DATA_ROWS",
  "BLANK_HEADER", "DUPLICATE_HEADER", "INCONSISTENT_COLUMN_COUNT", "MISSING_MAPPING",
  "MULTIPLE_ADMINISTRATOR_MAPPINGS", "INVALID_TEMPLATE", "MAPPING_TOO_COMPLEX", "UNKNOWN_TEMPLATE_HEADER",
  "UNKNOWN_DIRECT_COLUMN", "INVALID_COLUMN_REFERENCE", "COLUMN_OUT_OF_RANGE", "HEADER_REFERENCE_NOT_ALLOWED",
  "REQUIRED_VALUE", "VALUE_TOO_LONG", "INVALID_EMAIL", "INVALID_BOOLEAN", "DUPLICATE_CSV_EMAIL",
  "EXISTING_EMAIL_CONFLICT", "MANAGER_NOT_FOUND", "SELF_MANAGER", "REPORTING_CYCLE",
  "SELF_ADMIN_CHANGE_NOT_ALLOWED", "ADMINISTRATOR_REQUIRED",
];
const overwriteFields: UserImportOverwriteField[] = ["FULL_NAME", "EMAIL", "MANAGER", "TEAM", "JOB_ROLE", "SUPPLIER_NAME", "ADMINISTRATOR"];
const rowActions: UserImportRowAction[] = ["CREATE", "REPLACE", "SKIP", "INVALID"];

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

function isEnum<T extends string>(value: unknown, values: readonly T[]): value is T {
  return typeof value === "string" && values.includes(value as T);
}

function isNullableString(value: unknown): value is string | null {
  return value === null || typeof value === "string";
}

function isNullableBoolean(value: unknown): value is boolean | null {
  return value === null || typeof value === "boolean";
}

function isNonNegativeInteger(value: unknown): value is number {
  return Number.isSafeInteger(value) && (value as number) >= 0;
}

function isPositiveInteger(value: unknown): value is number {
  return Number.isSafeInteger(value) && (value as number) > 0;
}

function isNullableNonNegativeInteger(value: unknown): value is number | null {
  return value === null || isNonNegativeInteger(value);
}

function isUuid(value: unknown): value is string {
  return typeof value === "string"
    && /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/.test(value);
}

export function decodeUserImportConfirmationResult(value: unknown): UserImportConfirmationResult | null {
  if (!isRecord(value) || !isUuid(value.previewId)) return null;
  const countKeys = [
    "createdUsers", "updatedUsers", "createdJobRoles", "createdTeams", "organisationRevision",
  ] as const;
  if (!countKeys.every((key) => isNonNegativeInteger(value[key]))) return null;
  return {
    previewId: value.previewId,
    createdUsers: value.createdUsers as number,
    updatedUsers: value.updatedUsers as number,
    createdJobRoles: value.createdJobRoles as number,
    createdTeams: value.createdTeams as number,
    organisationRevision: value.organisationRevision as number,
  };
}

export function isStrongEtag(value: unknown): value is string {
  return typeof value === "string" && /^"[^"\r\n]+"$/.test(value);
}

function decodeStringArray(value: unknown): string[] | null {
  return Array.isArray(value) && value.every((item) => typeof item === "string") ? [...value] : null;
}

function decodeArray<T>(value: unknown, decode: (item: unknown) => T | null): T[] | null {
  if (!Array.isArray(value)) return null;
  const decoded: T[] = [];
  for (const item of value) {
    const result = decode(item);
    if (result === null) return null;
    decoded.push(result);
  }
  return decoded;
}

function decodeMappings(value: unknown, administratorRequired: boolean): UserImportMappings | null {
  if (!isRecord(value)) return null;
  if (!isNullableString(value.fullNameTemplate) || !isNullableString(value.emailTemplate)
    || !isNullableString(value.jobRoleNameTemplate) || !isNullableString(value.managerEmailTemplate)
    || !isNullableString(value.teamNameTemplate) || !isNullableString(value.supplierNameTemplate)
    || !isNullableString(value.isAdminColumn) || !isNullableBoolean(value.fixedIsAdmin)) return null;
  const modes = Number(value.isAdminColumn !== null) + Number(value.fixedIsAdmin !== null);
  if (modes > 1 || (administratorRequired && modes !== 1)) return null;
  return {
    fullNameTemplate: value.fullNameTemplate,
    emailTemplate: value.emailTemplate,
    jobRoleNameTemplate: value.jobRoleNameTemplate,
    managerEmailTemplate: value.managerEmailTemplate,
    teamNameTemplate: value.teamNameTemplate,
    supplierNameTemplate: value.supplierNameTemplate,
    isAdminColumn: value.isAdminColumn,
    fixedIsAdmin: value.fixedIsAdmin,
  };
}

export function decodeUserImportDraftSettings(value: unknown): UserImportDraftSettings | null {
  if (!isRecord(value) || !isEnum(value.existingEmailStrategy, ["ERROR", "REPLACE", "SKIP"] as const)) return null;
  const decodedMappings = decodeMappings(value.mappings, false);
  return decodedMappings ? { mappings: decodedMappings, existingEmailStrategy: value.existingEmailStrategy } : null;
}

export function decodeImportIssue(value: unknown): UserImportIssue | null {
  if (!isRecord(value)
    || !isEnum(value.code, issueCodes)
    || !isEnum(value.phase, issuePhases)
    || !(value.recordNumber === null || isPositiveInteger(value.recordNumber))
    || !(value.field === null || isEnum(value.field, fields))
    || !isNullableString(value.sourceHeader)
    || !(value.sourceColumn === null || isPositiveInteger(value.sourceColumn))
    || typeof value.message !== "string") return null;
  return {
    code: value.code, phase: value.phase, recordNumber: value.recordNumber, field: value.field,
    sourceHeader: value.sourceHeader, sourceColumn: value.sourceColumn, message: value.message,
  };
}

function decodeColumn(value: unknown): UserImportColumn | null {
  if (!isRecord(value) || !isPositiveInteger(value.position) || !isNullableString(value.header)
    || typeof value.token !== "string") return null;
  const samples = decodeStringArray(value.samples);
  return samples ? { position: value.position, header: value.header, token: value.token, samples } : null;
}

function decodeMappingSamples(value: unknown): Partial<Record<UserImportField, string[]>> | null {
  if (!isRecord(value)) return null;
  const decoded: Partial<Record<UserImportField, string[]>> = {};
  for (const [key, samples] of Object.entries(value)) {
    if (!isEnum(key, fields)) continue;
    const values = decodeStringArray(samples);
    if (values === null) return null;
    decoded[key] = values;
  }
  return decoded;
}

export function decodeUserImportDraft(value: unknown): UserImportDraft | null {
  if (!isRecord(value) || !isUuid(value.id) || !isStrongEtag(value.etag)
    || value.etag !== `"draft:${value.id}:${draftEtagVersion(value.etag)}"`
    || !isEnum(value.firstRow, ["HEADER", "DATA"] as const)
    || !isNonNegativeInteger(value.parsedRowCount)) return null;
  const columns = decodeArray(value.columns, decodeColumn);
  const settings = decodeUserImportDraftSettings(value.settings);
  const mappingSamples = decodeMappingSamples(value.mappingSamples);
  const mappingErrors = decodeArray(value.mappingErrors, decodeImportIssue);
  const clearedMappings = Array.isArray(value.clearedMappings) && value.clearedMappings.every((item) => isEnum(item, fields))
    ? [...value.clearedMappings] as UserImportField[] : null;
  if (!columns || !settings || !mappingSamples || !mappingErrors || !clearedMappings) return null;
  return { id: value.id, etag: value.etag, firstRow: value.firstRow, parsedRowCount: value.parsedRowCount,
    columns, settings, mappingSamples, mappingErrors, clearedMappings };
}

function draftEtagVersion(etag: string): string | null {
  const match = /^"draft:[0-9a-f-]{36}:(0|[1-9][0-9]*)"$/.exec(etag);
  return match?.[1] ?? null;
}

function decodePreviewValues(value: unknown): UserImportPreviewRow["values"] | null {
  if (!isRecord(value) || !isNullableString(value.fullName) || !isNullableString(value.email)
    || !isNullableString(value.managerEmail) || !isNullableString(value.teamName)
    || !isNullableString(value.jobRoleName) || !isNullableString(value.supplierName)
    || !isNullableBoolean(value.isAdmin)) return null;
  return { fullName: value.fullName, email: value.email, managerEmail: value.managerEmail,
    teamName: value.teamName, jobRoleName: value.jobRoleName, supplierName: value.supplierName, isAdmin: value.isAdmin };
}

function decodePreviewRow(value: unknown): UserImportPreviewRow | null {
  if (!isRecord(value) || !isPositiveInteger(value.recordNumber) || !isEnum(value.action, rowActions)
    || !(value.existingUserId === null || isUuid(value.existingUserId))) return null;
  const values = decodePreviewValues(value.values);
  const overwrites = Array.isArray(value.overwriteFields) && value.overwriteFields.every((item) => isEnum(item, overwriteFields))
    ? [...value.overwriteFields] as UserImportOverwriteField[] : null;
  const errorCodes = Array.isArray(value.errorCodes) && value.errorCodes.every((item) => isEnum(item, issueCodes))
    ? [...value.errorCodes] as UserImportIssueCode[] : null;
  return values && overwrites && errorCodes
    ? { recordNumber: value.recordNumber, action: value.action, existingUserId: value.existingUserId, values,
      overwriteFields: overwrites, errorCodes }
    : null;
}

function decodeTeam(value: unknown): UserImportPreview["newTeams"][number] | null {
  return isRecord(value) && typeof value.name === "string" && /^#[0-9a-fA-F]{6}$/.test(String(value.colour))
    && isNonNegativeInteger(value.referencedRowCount)
    ? { name: value.name, colour: String(value.colour), referencedRowCount: value.referencedRowCount } : null;
}

function decodeJobRole(value: unknown): UserImportPreview["newJobRoles"][number] | null {
  return isRecord(value) && typeof value.name === "string" && isNonNegativeInteger(value.referencedRowCount)
    ? { name: value.name, referencedRowCount: value.referencedRowCount } : null;
}

function decodeSummary(value: unknown): UserImportPreview["summary"] | null {
  if (!isRecord(value)) return null;
  const keys = ["totalRows", "createRows", "replaceRows", "skipRows", "invalidRows", "errorCount", "overwriteRows",
    "newTeams", "newJobRoles", "proposedAdministratorCount"] as const;
  if (!keys.every((key) => isNonNegativeInteger(value[key]))) return null;
  return Object.fromEntries(keys.map((key) => [key, value[key]])) as UserImportPreview["summary"];
}

export function decodeUserImportPreview(value: unknown): UserImportPreview | null {
  if (!isRecord(value) || !isUuid(value.id) || !isStrongEtag(value.etag)
    || !isEnum(value.firstRow, ["HEADER", "DATA"] as const)
    || !isEnum(value.existingEmailStrategy, ["ERROR", "REPLACE", "SKIP"] as const)
    || !isNullableNonNegativeInteger(value.capturedOrganisationRevision)
    || !isNullableNonNegativeInteger(value.currentOrganisationRevision)
    || typeof value.valid !== "boolean" || typeof value.stale !== "boolean" || typeof value.confirmed !== "boolean"
    || typeof value.confirmable !== "boolean" || typeof value.revalidatable !== "boolean") return null;
  const mappings = decodeMappings(value.mappings, true);
  const rows = decodeArray(value.rows, decodePreviewRow);
  const errors = decodeArray(value.errors, decodeImportIssue);
  const newTeams = decodeArray(value.newTeams, decodeTeam);
  const newJobRoles = decodeArray(value.newJobRoles, decodeJobRole);
  const summary = decodeSummary(value.summary);
  if (!mappings || !rows || !errors || !newTeams || !newJobRoles || !summary) return null;
  return { id: value.id, etag: value.etag, firstRow: value.firstRow,
    existingEmailStrategy: value.existingEmailStrategy, mappings,
    capturedOrganisationRevision: value.capturedOrganisationRevision,
    currentOrganisationRevision: value.currentOrganisationRevision,
    valid: value.valid, stale: value.stale, confirmed: value.confirmed,
    confirmable: value.confirmable, revalidatable: value.revalidatable,
    rows, errors, newTeams, newJobRoles, summary };
}

export function decodeUserImportWorkflow(value: unknown): Exclude<UserImportWorkflow, { kind: "empty" }> | null {
  if (!isRecord(value)) return null;
  if (value.kind === "DRAFT" && value.preview === null) {
    const draft = decodeUserImportDraft(value.draft);
    return draft ? { kind: "draft", draft } : null;
  }
  if (value.kind === "PREVIEW" && value.draft === null) {
    const preview = decodeUserImportPreview(value.preview);
    return preview ? { kind: "preview", preview } : null;
  }
  return null;
}

