import { TEAM_COLOUR_PATTERN } from "../teams/model";

export type OrganisationHealthTeamSize = {
  teamId: string;
  teamName: string;
  colour: string;
  memberCount: number;
};

export type OrganisationHealthStructure = {
  managerCount: number;
  averageManagerSpan: number;
  maximumManagerSpan: number;
  averageReportingDepth: number;
  maximumReportingDepth: number;
};

export type OrganisationHealthOverview = {
  totalPositions: number;
  occupiedPositions: number;
  vacantPositions: number;
  vacancyRate: number;
  totalPeople: number;
  contractorCount: number;
  totalTeams: number;
  teamSizes: OrganisationHealthTeamSize[];
  structure: OrganisationHealthStructure;
};

export type OrganisationHealthPerson = { userId: string; fullName: string };
export type OrganisationHealthTeam = { teamId: string; teamName: string };
export type SimilarJobRoles = {
  firstRoleId: string;
  firstRoleName: string;
  secondRoleId: string;
  secondRoleName: string;
};
export type OrganisationHealthPosition = {
  positionId: string;
  jobRoleName: string;
  occupantFullName: string | null;
  vacant: boolean;
};
export type WideManagerSpan = OrganisationHealthPosition & { directReportCount: number };

export type OrganisationHealthAttention = {
  additionalRootCount: number;
  rootCandidates: OrganisationHealthPosition[];
  positionsWithoutTeams: OrganisationHealthPosition[];
  incompleteProfiles: OrganisationHealthPerson[];
  onePersonTeams: OrganisationHealthTeam[];
  similarJobRoles: SimilarJobRoles[];
  wideManagerSpans: WideManagerSpan[];
  vacantManagers: WideManagerSpan[];
};

export type OrganisationHealth = {
  overview: OrganisationHealthOverview;
  attention?: OrganisationHealthAttention;
};

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

function exactKeys(value: Record<string, unknown>, keys: string[]): boolean {
  return Object.keys(value).length === keys.length && keys.every((key) => Object.hasOwn(value, key));
}

function unique<T>(values: T[], key: (value: T) => string): boolean {
  return new Set(values.map(key)).size === values.length;
}

function isCount(value: unknown): value is number {
  return Number.isSafeInteger(value) && (value as number) >= 0;
}

function isAverage(value: unknown): value is number {
  return typeof value === "number" && Number.isFinite(value) && value >= 0;
}

function isUuid(value: unknown): value is string {
  return typeof value === "string"
    && /^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i.test(value);
}

function isName(value: unknown): value is string {
  return typeof value === "string" && value.trim().length > 0;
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

function decodeTeamSize(value: unknown): OrganisationHealthTeamSize | null {
  if (!isRecord(value) || !exactKeys(value, ["teamId", "teamName", "colour", "memberCount"])) return null;
  const { teamId, teamName, colour, memberCount } = value;
  if (!isUuid(teamId) || !isName(teamName) || typeof colour !== "string"
    || !TEAM_COLOUR_PATTERN.test(colour) || !isCount(memberCount)) return null;
  return { teamId, teamName, colour, memberCount };
}

function decodeStructure(value: unknown): OrganisationHealthStructure | null {
  if (!isRecord(value) || !exactKeys(value, ["managerCount", "averageManagerSpan", "maximumManagerSpan", "averageReportingDepth", "maximumReportingDepth"])) return null;
  const {
    managerCount,
    averageManagerSpan,
    maximumManagerSpan,
    averageReportingDepth,
    maximumReportingDepth,
  } = value;
  if (!isCount(managerCount) || !isAverage(averageManagerSpan) || !isCount(maximumManagerSpan)
    || !isAverage(averageReportingDepth) || !isCount(maximumReportingDepth)) return null;
  if (averageManagerSpan > maximumManagerSpan || averageReportingDepth > maximumReportingDepth) return null;
  return {
    managerCount,
    averageManagerSpan,
    maximumManagerSpan,
    averageReportingDepth,
    maximumReportingDepth,
  };
}

function decodeOverview(value: unknown): OrganisationHealthOverview | null {
  if (!isRecord(value) || !exactKeys(value, ["totalPeople", "contractorCount", "totalTeams", "totalPositions", "occupiedPositions", "vacantPositions", "vacancyRate", "teamSizes", "structure"])) return null;
  const { totalPeople, contractorCount, totalTeams, totalPositions, occupiedPositions, vacantPositions, vacancyRate } = value;
  const teamSizes = decodeArray(value.teamSizes, decodeTeamSize);
  const structure = decodeStructure(value.structure);
  if (!isCount(totalPeople) || !isCount(contractorCount) || !isCount(totalTeams)
    || !isCount(totalPositions) || !isCount(occupiedPositions) || !isCount(vacantPositions)
    || !isAverage(vacancyRate) || vacancyRate > 100
    || teamSizes === null || structure === null) return null;
  if (occupiedPositions + vacantPositions !== totalPositions || occupiedPositions > totalPeople
    || contractorCount > totalPeople || teamSizes.length !== totalTeams
    || teamSizes.reduce((sum, team) => sum + team.memberCount, 0) > occupiedPositions
    || structure.managerCount > totalPositions
    || (vacantPositions === 0 && vacancyRate !== 0)
    || (totalPositions > 0 && vacantPositions === totalPositions && vacancyRate !== 100)) return null;
  if (new Set(teamSizes.map((team) => team.teamId)).size !== teamSizes.length) return null;
  return { totalPeople, contractorCount, totalTeams, totalPositions, occupiedPositions, vacantPositions, vacancyRate, teamSizes, structure };
}

function decodePerson(value: unknown): OrganisationHealthPerson | null {
  if (!isRecord(value) || !exactKeys(value, ["userId", "fullName"]) || !isUuid(value.userId) || !isName(value.fullName)) return null;
  return { userId: value.userId, fullName: value.fullName };
}

function decodeTeam(value: unknown): OrganisationHealthTeam | null {
  if (!isRecord(value) || !exactKeys(value, ["teamId", "teamName"]) || !isUuid(value.teamId) || !isName(value.teamName)) return null;
  return { teamId: value.teamId, teamName: value.teamName };
}

function decodeSimilarRoles(value: unknown): SimilarJobRoles | null {
  if (!isRecord(value) || !exactKeys(value, ["firstRoleId", "firstRoleName", "secondRoleId", "secondRoleName"]) || !isUuid(value.firstRoleId) || !isName(value.firstRoleName)
    || !isUuid(value.secondRoleId) || !isName(value.secondRoleName)) return null;
  return {
    firstRoleId: value.firstRoleId,
    firstRoleName: value.firstRoleName,
    secondRoleId: value.secondRoleId,
    secondRoleName: value.secondRoleName,
  };
}

const positionKeys = ["positionId", "jobRoleName", "occupantFullName", "vacant"];

function positionFields(value: Record<string, unknown>): OrganisationHealthPosition | null {
  if (!isUuid(value.positionId) || !isName(value.jobRoleName) || typeof value.vacant !== "boolean"
    || (value.vacant ? value.occupantFullName !== null : !isName(value.occupantFullName))) return null;
  return { positionId: value.positionId, jobRoleName: value.jobRoleName,
    occupantFullName: value.occupantFullName as string | null, vacant: value.vacant };
}

function decodePosition(value: unknown): OrganisationHealthPosition | null {
  return isRecord(value) && exactKeys(value, positionKeys) ? positionFields(value) : null;
}

function decodeWideSpan(value: unknown): WideManagerSpan | null {
  if (!isRecord(value) || !exactKeys(value, [...positionKeys, "directReportCount"])
    || !isCount(value.directReportCount) || value.directReportCount === 0) return null;
  const position = positionFields(value);
  return position ? { ...position, directReportCount: value.directReportCount } : null;
}

function decodeAttention(value: unknown): OrganisationHealthAttention | null {
  if (!isRecord(value) || !exactKeys(value, ["additionalRootCount", "rootCandidates", "positionsWithoutTeams", "incompleteProfiles", "onePersonTeams", "similarJobRoles", "wideManagerSpans", "vacantManagers"]) || !isCount(value.additionalRootCount)) return null;
  const rootCandidates = decodeArray(value.rootCandidates, decodePosition);
  const positionsWithoutTeams = decodeArray(value.positionsWithoutTeams, decodePosition);
  const incompleteProfiles = decodeArray(value.incompleteProfiles, decodePerson);
  const onePersonTeams = decodeArray(value.onePersonTeams, decodeTeam);
  const similarJobRoles = decodeArray(value.similarJobRoles, decodeSimilarRoles);
  const wideManagerSpans = decodeArray(value.wideManagerSpans, decodeWideSpan);
  const vacantManagers = decodeArray(value.vacantManagers, decodeWideSpan);
  if (rootCandidates === null || positionsWithoutTeams === null || incompleteProfiles === null
    || onePersonTeams === null || similarJobRoles === null || wideManagerSpans === null || vacantManagers === null) return null;
  if (!unique(rootCandidates, p => p.positionId) || !unique(positionsWithoutTeams, p => p.positionId)
    || !unique(wideManagerSpans, p => p.positionId) || !unique(vacantManagers, p => p.positionId)
    || !unique(incompleteProfiles, p => p.userId) || !unique(onePersonTeams, t => t.teamId)
    || vacantManagers.some(p => !p.vacant) || wideManagerSpans.some(p => p.directReportCount <= 10)) return null;
  if (rootCandidates.length !== (value.additionalRootCount === 0 ? 0 : value.additionalRootCount + 1)) return null;
  return {
    additionalRootCount: value.additionalRootCount,
    rootCandidates,
    positionsWithoutTeams,
    incompleteProfiles,
    onePersonTeams,
    similarJobRoles,
    wideManagerSpans,
    vacantManagers,
  };
}

export function decodeOrganisationHealth(value: unknown): OrganisationHealth | null {
  if (!isRecord(value) || !exactKeys(value, Object.hasOwn(value, "attention") ? ["overview", "attention"] : ["overview"])) return null;
  const overview = decodeOverview(value.overview);
  if (!overview) return null;
  if (!Object.hasOwn(value, "attention")) return { overview };
  const attention = decodeAttention(value.attention);
  return attention ? { overview, attention } : null;
}
