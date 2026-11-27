import type { TeamResponse, TeamListResponse, TeamRequest } from "../../api/generated/types.gen";

export type Team = TeamResponse;
export type TeamListItem = TeamListResponse;

export type TeamOption = Pick<Team, "id" | "name">;

export type TeamSearchOption = Team;

export type TeamInput = TeamRequest;

export const DEFAULT_TEAM_COLOUR = "#ffffff";
export const TEAM_COLOUR_PATTERN = /^#[0-9a-f]{6}$/;
export const TEAM_COLOUR_INPUT_PATTERN = /^#[0-9a-f]{6}$/i;

export function toTeamOption(team: Team): TeamOption {
  return { id: team.id, name: team.name };
}
