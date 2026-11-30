import type { PositionRequest, PositionOccupantRequest } from "../../api/generated/types.gen";
import { z } from "zod";
import {
  zListPositionsResponse,
  zGetPositionResponse,
  zCreatePositionResponse,
  zReplacePositionResponse,
  zAssignPositionOccupantResponse,
} from "../../api/generated/zod.gen";
import { canonicalUuidPattern } from "../../api/canonical-uuid";
import { parseApiResponse } from "../../api/parse-response";
import { parseApiError } from "../../conflict-response";
import type { ApiRequest } from "../../auth/session";
import { type Position, type PositionInput, type PositionOption } from "./model";

export type PositionListResult =
  { status: "success"; positions: Position[] } | { status: "failure" };
export type PositionOptionListResult =
  { status: "success"; positions: PositionOption[] } | { status: "failure" };

const positionOptionListSchema = z.array(
  z
    .object({
      id: z.string().regex(canonicalUuidPattern),
      fullName: z.string().nullable(),
      jobRole: z.string(),
      team: z.string().nullable(),
    })
    .strict(),
);

export type PositionMutationResult =
  { status: "success"; position: Position } | { status: "failure" };

const jsonHeaders = { Accept: "application/json", "Content-Type": "application/json" };

export async function listPositions(request: ApiRequest): Promise<PositionListResult> {
  try {
    const result = await request("/api/positions", { method: "GET" });
    if (result.kind !== "success" || !result.response.ok) return { status: "failure" };
    const positions = parseApiResponse(zListPositionsResponse, await result.response.json());
    return positions === null ? { status: "failure" } : { status: "success", positions };
  } catch {
    return { status: "failure" };
  }
}

async function loadPositionOptions(
  request: ApiRequest,
  path: "/api/position-options" | "/api/setup/position-options",
): Promise<PositionOptionListResult> {
  try {
    const result = await request(path, { method: "GET" });
    if (result.kind !== "success" || !result.response.ok) return { status: "failure" };
    const positions = parseApiResponse(positionOptionListSchema, await result.response.json());
    return positions === null ? { status: "failure" } : { status: "success", positions };
  } catch {
    return { status: "failure" };
  }
}

export function listPositionOptions(request: ApiRequest): Promise<PositionOptionListResult> {
  return loadPositionOptions(request, "/api/position-options");
}

export function listSetupPositionOptions(request: ApiRequest): Promise<PositionOptionListResult> {
  return loadPositionOptions(request, "/api/setup/position-options");
}

export async function getPosition(
  request: ApiRequest,
  id: string,
): Promise<PositionMutationResult> {
  try {
    const result = await request(`/api/positions/${encodeURIComponent(id)}`, { method: "GET" });
    if (result.kind !== "success" || !result.response.ok) return { status: "failure" };
    const position = parseApiResponse(zGetPositionResponse, await result.response.json());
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
      body: JSON.stringify({ managerPositionId, teamId, jobRoleId } satisfies PositionRequest),
    });
    if (result.kind !== "success" || !result.response.ok) return { status: "failure" };
    const position = parseApiResponse(
      method === "POST" ? zCreatePositionResponse : zReplacePositionResponse,
      await result.response.json(),
    );
    return position === null ? { status: "failure" } : { status: "success", position };
  } catch {
    return { status: "failure" };
  }
}

export function createPosition(
  request: ApiRequest,
  input: PositionInput,
): Promise<PositionMutationResult> {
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
      body: JSON.stringify({ userId } satisfies PositionOccupantRequest),
    });
    if (result.kind !== "success" || !result.response.ok) return { status: "failure" };
    const position = parseApiResponse(
      zAssignPositionOccupantResponse,
      await result.response.json(),
    );
    return position === null ? { status: "failure" } : { status: "success", position };
  } catch {
    return { status: "failure" };
  }
}

export type DeletePositionResult = "deleted" | "occupied" | "has-reports" | "failure";

export async function deletePosition(
  request: ApiRequest,
  id: string,
): Promise<DeletePositionResult> {
  try {
    const result = await request(`/api/positions/${encodeURIComponent(id)}`, { method: "DELETE" });
    if (result.kind !== "success") return "failure";
    if (result.response.status === 204) return "deleted";
    if (result.response.status !== 409) return "failure";
    const payload = await parseApiError(result.response);
    if (payload?.code === "POSITION_OCCUPIED") return "occupied";
    if (payload?.code === "POSITION_IN_USE") return "has-reports";
    return "failure";
  } catch {
    return "failure";
  }
}
