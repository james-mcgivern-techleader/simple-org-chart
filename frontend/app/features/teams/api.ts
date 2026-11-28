import {
  zApiError,
  zCreateTeamResponse,
  zGetTeamResponse,
  zListTeamsResponse,
  zReplaceTeamResponse,
  zSearchTeamsResponse,
} from "../../api/generated/zod.gen";
import { parseApiResponse } from "../../api/parse-response";
import type { ApiRequest } from "../../auth/session";
import { type Team, type TeamInput, type TeamListItem } from "./model";

export type TeamListResult = { status: "success"; teams: TeamListItem[] } | { status: "failure" };

export type TeamMutationResult = { status: "success"; team: Team } | { status: "failure" };

export type TeamSearchResult = { status: "success"; teams: Team[] } | { status: "failure" };

export type TeamGetResult = TeamMutationResult;

export type DeleteTeamResult = "deleted" | "in-use" | "failure";

const jsonHeaders = {
  Accept: "application/json",
  "Content-Type": "application/json",
};

export async function listTeams(request: ApiRequest): Promise<TeamListResult> {
  try {
    const result = await request("/api/teams");
    if (result.kind !== "success" || !result.response.ok) {
      return { status: "failure" };
    }
    const teams = parseApiResponse(zListTeamsResponse, await result.response.json());
    return teams ? { status: "success", teams } : { status: "failure" };
  } catch {
    return { status: "failure" };
  }
}

export async function searchTeams(request: ApiRequest, query: string): Promise<TeamSearchResult> {
  const parameters = new URLSearchParams({ query });
  try {
    const result = await request(`/api/teams/search?${parameters.toString()}`);
    if (result.kind !== "success" || !result.response.ok) {
      return { status: "failure" };
    }
    const teams = parseApiResponse(zSearchTeamsResponse, await result.response.json());
    return teams ? { status: "success", teams } : { status: "failure" };
  } catch {
    return { status: "failure" };
  }
}

export async function getTeam(request: ApiRequest, id: string): Promise<TeamGetResult> {
  try {
    const result = await request(`/api/teams/${encodeURIComponent(id)}`);
    if (result.kind !== "success" || !result.response.ok) {
      return { status: "failure" };
    }
    const team = parseApiResponse(zGetTeamResponse, await result.response.json());
    return team ? { status: "success", team } : { status: "failure" };
  } catch {
    return { status: "failure" };
  }
}

async function saveTeam(
  request: ApiRequest,
  path: string,
  method: "POST" | "PUT",
  input: TeamInput,
): Promise<TeamMutationResult> {
  try {
    const result = await request(path, {
      method,
      headers: jsonHeaders,
      body: JSON.stringify(input),
    });
    if (result.kind !== "success" || !result.response.ok) {
      return { status: "failure" };
    }
    const team = parseApiResponse(
      method === "POST" ? zCreateTeamResponse : zReplaceTeamResponse,
      await result.response.json(),
    );
    return team ? { status: "success", team } : { status: "failure" };
  } catch {
    return { status: "failure" };
  }
}

export function createTeam(request: ApiRequest, input: TeamInput): Promise<TeamMutationResult> {
  return saveTeam(request, "/api/teams", "POST", input);
}

export function updateTeam(
  request: ApiRequest,
  id: string,
  input: TeamInput,
): Promise<TeamMutationResult> {
  return saveTeam(request, `/api/teams/${id}`, "PUT", input);
}

export async function deleteTeam(request: ApiRequest, id: string): Promise<DeleteTeamResult> {
  try {
    const result = await request(`/api/teams/${encodeURIComponent(id)}`, { method: "DELETE" });
    if (result.kind !== "success") return "failure";
    if (result.response.ok) return "deleted";
    if (result.response.status !== 409) return "failure";
    const error = parseApiResponse(zApiError, await result.response.json());
    return error?.code === "TEAM_IN_USE" ? "in-use" : "failure";
  } catch {
    return "failure";
  }
}
