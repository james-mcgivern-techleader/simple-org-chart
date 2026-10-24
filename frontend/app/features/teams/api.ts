import type { ApiRequest } from "../../auth/session";
import { decodeTeam, decodeTeams, type Team, type TeamInput } from "./model";

export type TeamListResult =
  | { status: "success"; teams: Team[] }
  | { status: "failure" };

export type TeamMutationResult =
  | { status: "success"; team: Team }
  | { status: "failure" };

export type TeamSearchResult = TeamListResult;

export type TeamGetResult = TeamMutationResult;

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
    const teams = decodeTeams(await result.response.json());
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
    const teams = decodeTeams(await result.response.json());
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
    const team = decodeTeam(await result.response.json());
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
    const team = decodeTeam(await result.response.json());
    return team ? { status: "success", team } : { status: "failure" };
  } catch {
    return { status: "failure" };
  }
}

export function createTeam(request: ApiRequest, input: TeamInput): Promise<TeamMutationResult> {
  return saveTeam(request, "/api/teams", "POST", input);
}

export function updateTeam(request: ApiRequest, id: string, input: TeamInput): Promise<TeamMutationResult> {
  return saveTeam(request, `/api/teams/${id}`, "PUT", input);
}
