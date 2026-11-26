import type { ApiRequest } from "../../auth/session";
import { decodePosition, decodePositions, type Position, type PositionInput } from "./model";

export type PositionListResult =
  | { status: "success"; positions: Position[] }
  | { status: "failure" };

export type PositionMutationResult =
  | { status: "success"; position: Position }
  | { status: "failure" };

const jsonHeaders = { Accept: "application/json", "Content-Type": "application/json" };

export async function listPositions(request: ApiRequest): Promise<PositionListResult> {
  try {
    const result = await request("/api/positions", { method: "GET" });
    if (result.kind !== "success" || !result.response.ok) return { status: "failure" };
    const positions = decodePositions(await result.response.json());
    return positions === null ? { status: "failure" } : { status: "success", positions };
  } catch {
    return { status: "failure" };
  }
}

export async function getPosition(request: ApiRequest, id: string): Promise<PositionMutationResult> {
  try {
    const result = await request(`/api/positions/${encodeURIComponent(id)}`, { method: "GET" });
    if (result.kind !== "success" || !result.response.ok) return { status: "failure" };
    const position = decodePosition(await result.response.json());
    return position === null ? { status: "failure" } : { status: "success", position };
  } catch {
    return { status: "failure" };
  }
}

async function savePosition(
  request: ApiRequest,
  path: string,
  method: "POST" | "PUT",
  input: PositionInput,
): Promise<PositionMutationResult> {
  try {
    const { managerPositionId, teamId, jobRoleId } = input;
    const result = await request(path, {
      method,
      headers: jsonHeaders,
      body: JSON.stringify({ managerPositionId, teamId, jobRoleId }),
    });
    if (result.kind !== "success" || !result.response.ok) return { status: "failure" };
    const position = decodePosition(await result.response.json());
    return position === null ? { status: "failure" } : { status: "success", position };
  } catch {
    return { status: "failure" };
  }
}

export function createPosition(request: ApiRequest, input: PositionInput): Promise<PositionMutationResult> {
  return savePosition(request, "/api/positions", "POST", input);
}

export function replacePosition(
  request: ApiRequest,
  id: string,
  input: PositionInput,
): Promise<PositionMutationResult> {
  return savePosition(request, `/api/positions/${encodeURIComponent(id)}`, "PUT", input);
}

export async function assignPositionOccupant(
  request: ApiRequest,
  positionId: string,
  userId: string,
): Promise<PositionMutationResult> {
  try {
    const result = await request(`/api/positions/${encodeURIComponent(positionId)}/occupant`, {
      method: "PUT",
      headers: jsonHeaders,
      body: JSON.stringify({ userId }),
    });
    if (result.kind !== "success" || !result.response.ok) return { status: "failure" };
    const position = decodePosition(await result.response.json());
    return position === null ? { status: "failure" } : { status: "success", position };
  } catch {
    return { status: "failure" };
  }
}
