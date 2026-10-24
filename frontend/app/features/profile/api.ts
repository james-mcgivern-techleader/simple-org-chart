import type { ApiRequest } from "../../auth/session";
import { normalizeSupplierName } from "../users/model";
import { decodeProfile, type Profile, type ProfileInput } from "./model";

export type ProfileResult =
  | { status: "success"; profile: Profile }
  | { status: "failure" };

async function profileResult(response: Awaited<ReturnType<ApiRequest>>): Promise<ProfileResult> {
  if (response.kind !== "success" || !response.response.ok) {
    return { status: "failure" };
  }
  const profile = decodeProfile(await response.response.json());
  return profile ? { status: "success", profile } : { status: "failure" };
}

export async function loadProfile(request: ApiRequest): Promise<ProfileResult> {
  try {
    return await profileResult(await request("/api/profile"));
  } catch {
    return { status: "failure" };
  }
}

export async function saveProfile(
  request: ApiRequest,
  input: ProfileInput,
): Promise<ProfileResult> {
  try {
    const { fullName, managerId, teamId, jobRoleId, supplierName } = input;
    return await profileResult(await request("/api/profile", {
      method: "PUT",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        fullName,
        managerId,
        teamId,
        jobRoleId,
        supplierName: normalizeSupplierName(supplierName),
      }),
    }));
  } catch {
    return { status: "failure" };
  }
}
