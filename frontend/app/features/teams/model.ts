export type Team = {
  id: string;
  name: string;
  colour: string;
};

export type TeamListItem = Team & {
  teamSize: number;
};

export type TeamOption = Pick<Team, "id" | "name">;

export type TeamSearchOption = Team;

export type TeamInput = Pick<Team, "name" | "colour">;

export const DEFAULT_TEAM_COLOUR = "#ffffff";
export const TEAM_COLOUR_PATTERN = /^#[0-9a-f]{6}$/;
export const TEAM_COLOUR_INPUT_PATTERN = /^#[0-9a-f]{6}$/i;

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null;
}

export function decodeTeam(value: unknown): Team | null {
  if (
    !isRecord(value)
    || typeof value.id !== "string"
    || typeof value.name !== "string"
    || typeof value.colour !== "string"
    || !TEAM_COLOUR_PATTERN.test(value.colour)
  ) {
    return null;
  }
  return { id: value.id, name: value.name, colour: value.colour };
}

export function decodeTeamListItem(value: unknown): TeamListItem | null {
  const team = decodeTeam(value);
  if (!team || !isRecord(value) || !Number.isSafeInteger(value.teamSize) || (value.teamSize as number) < 0) {
    return null;
  }
  return { ...team, teamSize: value.teamSize as number };
}

export function decodeTeams(value: unknown): TeamListItem[] | null {
  if (!Array.isArray(value)) {
    return null;
  }
  const teams: TeamListItem[] = [];
  for (const item of value) {
    const team = decodeTeamListItem(item);
    if (!team) {
      return null;
    }
    teams.push(team);
  }
  return teams;
}

export function decodeTeamSearchResults(value: unknown): Team[] | null {
  if (!Array.isArray(value)) {
    return null;
  }
  const teams: Team[] = [];
  for (const item of value) {
    const team = decodeTeam(item);
    if (!team) {
      return null;
    }
    teams.push(team);
  }
  return teams;
}

export function toTeamOption(team: Team): TeamOption {
  return { id: team.id, name: team.name };
}
