import type {
  ProfileFieldDefinitionRequest,
  ProfileFieldDefinitionResponse,
} from "../../api/generated/types.gen";
import {
  zCreateProfileFieldDefinitionResponse,
  zListProfileFieldDefinitionsResponse,
  zReplaceProfileFieldDefinitionResponse,
} from "../../api/generated/zod.gen";
import { parseApiResponse } from "../../api/parse-response";
import { parseApiError } from "../../conflict-response";
import type { ApiRequest } from "../../auth/session";

export type DefinitionListResult =
  { status: "success"; definitions: ProfileFieldDefinitionResponse[] } | { status: "failure" };
export type DefinitionSaveResult =
  | { status: "success"; definition: ProfileFieldDefinitionResponse }
  | {
      status: "stale" | "precondition-required" | "confirmation-required" | "conflict" | "failure";
    };
export type DefinitionDeleteResult = "deleted" | "stale" | "conflict" | "failure";

export async function listProfileFieldDefinitions(
  request: ApiRequest,
): Promise<DefinitionListResult> {
  try {
    const result = await request("/api/profile-field-definitions", { method: "GET" });
    if (result.kind !== "success" || !result.response.ok) return { status: "failure" };
    const definitions = parseApiResponse(
      zListProfileFieldDefinitionsResponse,
      await result.response.json(),
    );
    return definitions === null ? { status: "failure" } : { status: "success", definitions };
  } catch {
    return { status: "failure" };
  }
}

async function classifySave(
  response: Response,
): Promise<Exclude<DefinitionSaveResult, { status: "success" }>> {
  if (response.status === 412) return { status: "stale" };
  if (response.status === 428) return { status: "precondition-required" };
  if (response.status !== 409) return { status: "failure" };
  const error = await parseApiError(response);
  return {
    status:
      error?.code === "VISIBILITY_CONFIRMATION_REQUIRED" ? "confirmation-required" : "conflict",
  };
}

async function saveDefinition(
  request: ApiRequest,
  path: string,
  method: "POST" | "PUT",
  input: ProfileFieldDefinitionRequest,
  etag?: string,
): Promise<DefinitionSaveResult> {
  try {
    const result = await request(path, {
      method,
      headers: {
        Accept: "application/json",
        "Content-Type": "application/json",
        ...(etag ? { "If-Match": etag } : {}),
      },
      body: JSON.stringify(input),
    });
    if (result.kind !== "success") return { status: "failure" };
    if (!result.response.ok) return classifySave(result.response);
    const definition = parseApiResponse(
      method === "POST"
        ? zCreateProfileFieldDefinitionResponse
        : zReplaceProfileFieldDefinitionResponse,
      await result.response.json(),
    );
    return definition === null ? { status: "failure" } : { status: "success", definition };
  } catch {
    return { status: "failure" };
  }
}

export function createProfileFieldDefinition(
  request: ApiRequest,
  input: ProfileFieldDefinitionRequest,
): Promise<DefinitionSaveResult> {
  return saveDefinition(request, "/api/profile-field-definitions", "POST", input);
}

export function replaceProfileFieldDefinition(
  request: ApiRequest,
  definition: ProfileFieldDefinitionResponse,
  input: ProfileFieldDefinitionRequest,
): Promise<DefinitionSaveResult> {
  return saveDefinition(
    request,
    `/api/profile-field-definitions/${encodeURIComponent(definition.id)}`,
    "PUT",
    input,
    definition.etag,
  );
}

export async function deleteProfileFieldDefinition(
  request: ApiRequest,
  definition: ProfileFieldDefinitionResponse,
): Promise<DefinitionDeleteResult> {
  try {
    const result = await request(
      `/api/profile-field-definitions/${encodeURIComponent(definition.id)}`,
      { method: "DELETE", headers: { "If-Match": definition.etag } },
    );
    if (result.kind !== "success") return "failure";
    if (result.response.status === 204) return "deleted";
    if (result.response.status === 412) return "stale";
    if (result.response.status === 409) return "conflict";
    return "failure";
  } catch {
    return "failure";
  }
}
