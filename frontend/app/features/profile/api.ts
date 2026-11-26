import type { ApiRequest } from "../../auth/session";
import { isReportingCycleResponse } from "../../conflict-response";
import { normalizeSupplierName } from "../users/model";
import { decodeProfile, type Profile, type ProfileInput } from "./model";

export type ProfileLoadResult =
  | { status: "success"; profile: Profile }
  | { status: "failure" };

export type ProfileSaveResult =
  | { status: "success"; profile: Profile }
  | { status: "reporting-cycle" }
  | { status: "failure" };

async function profileResult(response: Awaited<ReturnType<ApiRequest>>): Promise<ProfileLoadResult> {
  if (response.kind !== "success" || !response.response.ok) {
    return { status: "failure" };
  }
  const profile = decodeProfile(await response.response.json());
  return profile ? { status: "success", profile } : { status: "failure" };
}

export async function loadProfile(request: ApiRequest): Promise<ProfileLoadResult> {
  try {
    return await profileResult(await request("/api/profile"));
  } catch {
    return { status: "failure" };
  }
}

export async function saveProfile(
  request: ApiRequest,
  input: ProfileInput,
): Promise<ProfileSaveResult> {
  try {
    const { fullName, managerPositionId, teamId, jobRoleId, supplierName } = input;
    const result = await request("/api/profile", {
      method: "PUT",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        fullName,
        managerPositionId,
        teamId,
        jobRoleId,
        supplierName: normalizeSupplierName(supplierName),
      }),
    });
    if (result.kind !== "success") return { status: "failure" };
    if (!result.response.ok) {
      return await isReportingCycleResponse(result.response)
        ? { status: "reporting-cycle" }
        : { status: "failure" };
    }
    const profile = decodeProfile(await result.response.json());
    return profile ? { status: "success", profile } : { status: "failure" };
  } catch {
    return { status: "failure" };
  }
}
