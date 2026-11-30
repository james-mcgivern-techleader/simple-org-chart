import type { CustomValueRequest, UserProfileRequest } from "../../api/generated/types.gen";
import {
  zApiError,
  zGetProfileResponse,
  zReplaceProfileBody,
  zReplaceProfileResponse,
  zStrongEtag,
} from "../../api/generated/zod.gen";
import { parseApiResponse } from "../../api/parse-response";
import type { ApiRequest } from "../../auth/session";
import { isReportingCycleResponse } from "../../conflict-response";
import { normalizeSupplierName } from "../users/model";
import { canonicalDecimal, type ProfileDraft, type ProfileResource } from "./model";

export type ProfileLoadResult =
  { status: "success"; resource: ProfileResource } | { status: "failure" };

export type ProfileSaveResult =
  | { status: "success"; resource: ProfileResource }
  | { status: "reporting-cycle" }
  | { status: "stale" }
  | { status: "precondition-required" }
  | { status: "failure" };

export type ProfilePhotoResult = { status: "success" } | { status: "failure" };

function strongEtag(response: Response): string | null {
  const result = zStrongEtag.safeParse(response.headers.get("ETag"));
  return result.success ? result.data : null;
}

async function profileResult(
  response: Awaited<ReturnType<ApiRequest>>,
): Promise<ProfileLoadResult> {
  if (response.kind !== "success" || !response.response.ok) {
    return { status: "failure" };
  }
  const profile = parseApiResponse(zGetProfileResponse, await response.response.json());
  const etag = strongEtag(response.response);
  return profile && etag
    ? { status: "success", resource: { profile, etag } }
    : { status: "failure" };
}

export async function loadProfile(request: ApiRequest): Promise<ProfileLoadResult> {
  try {
    return await profileResult(await request("/api/profile"));
  } catch {
    return { status: "failure" };
  }
}

function canonicalCustomValues(values: CustomValueRequest[]): CustomValueRequest[] | null {
  const result: CustomValueRequest[] = [];
  for (const value of values) {
    if (value.type !== "DECIMAL") {
      result.push(value);
      continue;
    }
    const canonical = canonicalDecimal(value.value);
    if (canonical === null) return null;
    result.push({ ...value, value: canonical });
  }
  return result;
}

function replacementBody(input: ProfileDraft): UserProfileRequest | null {
  const { fullName, managerPositionId, teamId, jobRoleId, supplierName, profile } = input;
  if (jobRoleId === null) return null;
  const customValues = canonicalCustomValues(profile.customValues);
  if (customValues === null) return null;
  const result = zReplaceProfileBody.safeParse({
    fullName,
    managerPositionId,
    teamId,
    jobRoleId,
    supplierName: normalizeSupplierName(supplierName),
    profile: { ...profile, customValues },
  } satisfies UserProfileRequest);
  return result.success ? result.data : null;
}

async function failedSaveResult(response: Response): Promise<ProfileSaveResult> {
  let error = null;
  try {
    error = parseApiResponse(zApiError, await response.clone().json());
  } catch {
    // Non-JSON failures remain generic.
  }
  if (response.status === 412 && error?.code === "PROFILE_STALE") return { status: "stale" };
  if (response.status === 428 && error?.code === "PROFILE_PRECONDITION_REQUIRED") {
    return { status: "precondition-required" };
  }
  return (await isReportingCycleResponse(response))
    ? { status: "reporting-cycle" }
    : { status: "failure" };
}

export async function saveProfile(
  request: ApiRequest,
  input: ProfileDraft,
): Promise<ProfileSaveResult> {
  try {
    const body = replacementBody(input);
    if (body === null) return { status: "failure" };
    const result = await request("/api/profile", {
      method: "PUT",
      headers: {
        Accept: "application/json",
        "Content-Type": "application/json",
        "If-Match": input.etag,
      },
      body: JSON.stringify(body),
    });
    if (result.kind !== "success") return { status: "failure" };
    if (!result.response.ok) return failedSaveResult(result.response);
    const savedProfile = parseApiResponse(zReplaceProfileResponse, await result.response.json());
    const responseEtag = strongEtag(result.response);
    return savedProfile && responseEtag
      ? { status: "success", resource: { profile: savedProfile, etag: responseEtag } }
      : { status: "failure" };
  } catch {
    return { status: "failure" };
  }
}

export async function uploadProfilePhoto(
  request: ApiRequest,
  photo: File,
): Promise<ProfilePhotoResult> {
  try {
    const body = new FormData();
    body.set("photo", photo);
    const result = await request("/api/profile/photo", { method: "PUT", body });
    return result.kind === "success" && result.response.status === 204
      ? { status: "success" }
      : { status: "failure" };
  } catch {
    return { status: "failure" };
  }
}

export async function removeProfilePhoto(request: ApiRequest): Promise<ProfilePhotoResult> {
  try {
    const result = await request("/api/profile/photo", { method: "DELETE" });
    return result.kind === "success" && result.response.status === 204
      ? { status: "success" }
      : { status: "failure" };
  } catch {
    return { status: "failure" };
  }
}
