import type { ApiRequest } from "../../auth/session";
import type { JobRoleInput } from "../job-roles/model";
import type { ProfileInput } from "../profile/model";
import type { TeamInput } from "../teams/model";
import { normalizeSupplierName } from "../users/model";
import { decodeSetupState, type SetupOwnerState } from "./model";

export type SetupMutationResult =
  | { status: "success"; setup: SetupOwnerState }
  | { status: "duplicate-job-role" }
  | { status: "failure" };

const jsonHeaders = { Accept: "application/json", "Content-Type": "application/json" };

async function mutate(
  request: ApiRequest,
  path: string,
  init: RequestInit,
  detectDuplicateJobRole = false,
): Promise<SetupMutationResult> {
  try {
    const result = await request(path, init);
    if (result.kind !== "success") return { status: "failure" };
    if (detectDuplicateJobRole && result.response.status === 409) {
      const body: unknown = await result.response.json();
      if (typeof body === "object" && body !== null
        && (body as Record<string, unknown>).code === "DUPLICATE_JOB_ROLE_NAME") {
        return { status: "duplicate-job-role" };
      }
    }
    if (!result.response.ok) return { status: "failure" };
    const setup = decodeSetupState(await result.response.json());
    return setup?.access === "OWNER" ? { status: "success", setup } : { status: "failure" };
  } catch {
    return { status: "failure" };
  }
}

export function createSetupJobRole(request: ApiRequest, input: JobRoleInput) {
  return mutate(request, "/api/setup/job-role", {
    method: "POST", headers: jsonHeaders, body: JSON.stringify(input),
  }, true);
}

export function createSetupTeam(request: ApiRequest, input: TeamInput) {
  return mutate(request, "/api/setup/team", {
    method: "POST", headers: jsonHeaders, body: JSON.stringify(input),
  });
}

export function skipSetupTeam(request: ApiRequest) {
  return mutate(request, "/api/setup/team/skip", { method: "POST", headers: { Accept: "application/json" } });
}

export function completeSetupProfile(request: ApiRequest, input: ProfileInput) {
  try {
    return mutate(request, "/api/setup/profile", {
      method: "PUT",
      headers: jsonHeaders,
      body: JSON.stringify({ ...input, supplierName: normalizeSupplierName(input.supplierName) }),
    });
  } catch {
    return Promise.resolve({ status: "failure" } as const);
  }
}
