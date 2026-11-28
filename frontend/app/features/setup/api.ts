import type { z } from "zod";

import type { ApiRequest } from "../../auth/session";
import type { SetupResponse, UserProfileRequest } from "../../api/generated/types.gen";
import {
  zApiError,
  zCreateSetupJobRoleResponse,
  zCreateSetupTeamResponse,
  zSkipSetupTeamResponse,
  zCompleteSetupProfileResponse,
} from "../../api/generated/zod.gen";
import { parseApiResponse } from "../../api/parse-response";
import type { JobRoleInput } from "../job-roles/model";
import type { ProfileInput } from "../profile/model";
import type { TeamInput } from "../teams/model";
import { normalizeSupplierName } from "../users/model";
import { toSetupState, type SetupOwnerState } from "./model";

export type SetupMutationResult =
  | { status: "success"; setup: SetupOwnerState }
  | { status: "duplicate-job-role" }
  | { status: "reporting-cycle" }
  | { status: "failure" };

const jsonHeaders = { Accept: "application/json", "Content-Type": "application/json" };
type RecognizedConflict = "duplicate-job-role" | "reporting-cycle";

async function mutate(
  request: ApiRequest,
  path: string,
  init: RequestInit,
  schema: z.ZodType<SetupResponse>,
  recognizedConflict?: RecognizedConflict,
): Promise<SetupMutationResult> {
  try {
    const result = await request(path, init);
    if (result.kind !== "success") return { status: "failure" };
    if (recognizedConflict && result.response.status === 409) {
      const error = parseApiResponse(zApiError, await result.response.json());
      if (recognizedConflict === "reporting-cycle" && error?.code === "REPORTING_CYCLE") {
        return { status: "reporting-cycle" };
      }
      if (
        recognizedConflict === "duplicate-job-role" &&
        error?.code === "DUPLICATE_JOB_ROLE_NAME"
      ) {
        return { status: "duplicate-job-role" };
      }
    }
    if (!result.response.ok) return { status: "failure" };
    const parsed = parseApiResponse(schema, await result.response.json());
    const setup = parsed && toSetupState(parsed);
    return setup?.access === "OWNER" ? { status: "success", setup } : { status: "failure" };
  } catch {
    return { status: "failure" };
  }
}

export function createSetupJobRole(request: ApiRequest, input: JobRoleInput) {
  return mutate(
    request,
    "/api/setup/job-role",
    {
      method: "POST",
      headers: jsonHeaders,
      body: JSON.stringify(input),
    },
    zCreateSetupJobRoleResponse,
    "duplicate-job-role",
  );
}

export function createSetupTeam(request: ApiRequest, input: TeamInput) {
  return mutate(
    request,
    "/api/setup/team",
    {
      method: "POST",
      headers: jsonHeaders,
      body: JSON.stringify(input),
    },
    zCreateSetupTeamResponse,
  );
}

export function skipSetupTeam(request: ApiRequest) {
  return mutate(
    request,
    "/api/setup/team/skip",
    { method: "POST", headers: { Accept: "application/json" } },
    zSkipSetupTeamResponse,
  );
}

export function completeSetupProfile(request: ApiRequest, input: ProfileInput) {
  try {
    const { fullName, managerPositionId, teamId, jobRoleId, supplierName } = input;
    if (jobRoleId === null) return Promise.resolve({ status: "failure" } as const);
    return mutate(
      request,
      "/api/setup/profile",
      {
        method: "PUT",
        headers: jsonHeaders,
        body: JSON.stringify({
          fullName,
          managerPositionId,
          teamId,
          jobRoleId,
          supplierName: normalizeSupplierName(supplierName),
        } satisfies UserProfileRequest),
      },
      zCompleteSetupProfileResponse,
      "reporting-cycle",
    );
  } catch {
    return Promise.resolve({ status: "failure" } as const);
  }
}
