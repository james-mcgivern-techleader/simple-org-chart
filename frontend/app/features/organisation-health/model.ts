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
export type WideManagerSpan = OrganisationHealthPerson & { directReportCount: number };

export type OrganisationHealthAttention = {
  additionalRootCount: number;
  rootCandidates: OrganisationHealthPerson[];
  peopleWithoutTeams: OrganisationHealthPerson[];
  incompleteProfiles: OrganisationHealthPerson[];
  onePersonTeams: OrganisationHealthTeam[];
  similarJobRoles: SimilarJobRoles[];
  wideManagerSpans: WideManagerSpan[];
};

export type OrganisationHealth = {
  overview: OrganisationHealthOverview;
  attention?: OrganisationHealthAttention;
};

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null && !Array.isArray(value);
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
  if (!isRecord(value)) return null;
  const { teamId, teamName, colour, memberCount } = value;
  if (!isUuid(teamId) || !isName(teamName) || typeof colour !== "string"
    || !TEAM_COLOUR_PATTERN.test(colour) || !isCount(memberCount)) return null;
  return { teamId, teamName, colour, memberCount };
}

function decodeStructure(value: unknown): OrganisationHealthStructure | null {
  if (!isRecord(value)) return null;
  const {
    managerCount,
    averageManagerSpan,
    maximumManagerSpan,
    averageReportingDepth,
    maximumReportingDepth,
  } = value;
  if (!isCount(managerCount) || !isAverage(averageManagerSpan) || !isCount(maximumManagerSpan)
    || !isAverage(averageReportingDepth) || !isCount(maximumReportingDepth)) return null;
  return {
    managerCount,
    averageManagerSpan,
    maximumManagerSpan,
    averageReportingDepth,
    maximumReportingDepth,
  };
}

function decodeOverview(value: unknown): OrganisationHealthOverview | null {
  if (!isRecord(value)) return null;
  const { totalPeople, contractorCount, totalTeams } = value;
  const teamSizes = decodeArray(value.teamSizes, decodeTeamSize);
  const structure = decodeStructure(value.structure);
  if (!isCount(totalPeople) || !isCount(contractorCount) || !isCount(totalTeams)
    || teamSizes === null || structure === null) return null;
  if (new Set(teamSizes.map((team) => team.teamId)).size !== teamSizes.length) return null;
  return { totalPeople, contractorCount, totalTeams, teamSizes, structure };
}

function decodePerson(value: unknown): OrganisationHealthPerson | null {
  if (!isRecord(value) || !isUuid(value.userId) || !isName(value.fullName)) return null;
  return { userId: value.userId, fullName: value.fullName };
}

function decodeTeam(value: unknown): OrganisationHealthTeam | null {
  if (!isRecord(value) || !isUuid(value.teamId) || !isName(value.teamName)) return null;
  return { teamId: value.teamId, teamName: value.teamName };
}

function decodeSimilarRoles(value: unknown): SimilarJobRoles | null {
  if (!isRecord(value) || !isUuid(value.firstRoleId) || !isName(value.firstRoleName)
    || !isUuid(value.secondRoleId) || !isName(value.secondRoleName)) return null;
  return {
    firstRoleId: value.firstRoleId,
    firstRoleName: value.firstRoleName,
    secondRoleId: value.secondRoleId,
    secondRoleName: value.secondRoleName,
  };
}

function decodeWideSpan(value: unknown): WideManagerSpan | null {
  const person = decodePerson(value);
  if (!person || !isRecord(value) || !isCount(value.directReportCount)) return null;
  return { ...person, directReportCount: value.directReportCount };
}

function decodeAttention(value: unknown): OrganisationHealthAttention | null {
  if (!isRecord(value) || !isCount(value.additionalRootCount)) return null;
  const rootCandidates = decodeArray(value.rootCandidates, decodePerson);
  const peopleWithoutTeams = decodeArray(value.peopleWithoutTeams, decodePerson);
  const incompleteProfiles = decodeArray(value.incompleteProfiles, decodePerson);
  const onePersonTeams = decodeArray(value.onePersonTeams, decodeTeam);
  const similarJobRoles = decodeArray(value.similarJobRoles, decodeSimilarRoles);
  const wideManagerSpans = decodeArray(value.wideManagerSpans, decodeWideSpan);
  if (rootCandidates === null || peopleWithoutTeams === null || incompleteProfiles === null
    || onePersonTeams === null || similarJobRoles === null || wideManagerSpans === null) return null;
  return {
    additionalRootCount: value.additionalRootCount,
    rootCandidates,
    peopleWithoutTeams,
    incompleteProfiles,
    onePersonTeams,
    similarJobRoles,
    wideManagerSpans,
  };
}

export function decodeOrganisationHealth(value: unknown): OrganisationHealth | null {
  if (!isRecord(value)) return null;
  const overview = decodeOverview(value.overview);
  if (!overview) return null;
  if (value.attention === undefined) return { overview };
  const attention = decodeAttention(value.attention);
  return attention ? { overview, attention } : null;
}
