import type {
  AdminPersonProfileRequest,
  AdminPersonProfileResponse,
  UserRequest,
} from "../../api/generated/types.gen";
import {
  zGetAdminPersonProfileResponse,
  zListUsersResponse,
  zGetUserResponse,
  zCreateUserResponse,
  zReplaceUserResponse,
  zSearchUsersResponse,
  zReplaceAdminPersonProfileResponse,
  zStrongEtag,
} from "../../api/generated/zod.gen";
import { parseApiResponse } from "../../api/parse-response";
import { parseApiError } from "../../conflict-response";
import type { ApiRequest } from "../../auth/session";
import {
  normalizeSupplierName,
  type ManagerOption,
  type User,
  type UserInput,
  type UserPage,
  type UserPageQuery,
  type UserSearchOption,
} from "./model";

export type ListUsersResult = { status: "success"; page: UserPage } | { status: "failure" };
export type SaveUserResult =
  | { status: "success"; user: User }
  | { status: "position-occupied" }
  | { status: "administrator-required" }
  | { status: "self-admin-change-not-allowed" }
  | { status: "failure" };
export type DeleteUserResult = "deleted" | "administrator-required" | "self-delete" | "failure";

async function classifySaveFailure(
  response: Response,
): Promise<Exclude<SaveUserResult, { status: "success" }>> {
  try {
    if (response.status !== 409) return { status: "failure" };
    const payload = await parseApiError(response);
    switch (payload?.code) {
      case "POSITION_OCCUPIED":
        return { status: "position-occupied" };
      case "ADMINISTRATOR_REQUIRED":
        return { status: "administrator-required" };
      case "SELF_ADMIN_CHANGE_NOT_ALLOWED":
        return { status: "self-admin-change-not-allowed" };
      default:
        return { status: "failure" };
    }
  } catch {
    return { status: "failure" };
  }
}

export async function listUsers(
  request: ApiRequest,
  query: UserPageQuery,
): Promise<ListUsersResult> {
  try {
    const parameters = new URLSearchParams({
      page: String(query.page),
      size: String(query.size),
      sort: query.sortField,
      direction: query.sortDirection,
    });
    if (query.searchQuery.length > 0) {
      parameters.set("searchField", query.searchField);
      parameters.set("query", query.searchQuery);
    }
    if (query.healthFilter !== null) parameters.set("healthFilter", query.healthFilter);
    const result = await request(`/api/users?${parameters.toString()}`, { method: "GET" });
    if (result.kind !== "success" || !result.response.ok) return { status: "failure" };
    const page = parseApiResponse(zListUsersResponse, await result.response.json());
    return page === null ? { status: "failure" } : { status: "success", page };
  } catch {
    return { status: "failure" };
  }
}

async function saveUser(
  request: ApiRequest,
  path: string,
  method: "POST" | "PUT",
  input: UserInput,
): Promise<SaveUserResult> {
  try {
    const result = await request(path, {
      method,
      headers: { Accept: "application/json", "Content-Type": "application/json" },
      body: JSON.stringify({
        fullName: input.fullName,
        email: input.email,
        positionId: input.positionId,
        supplierName: normalizeSupplierName(input.supplierName),
        roles: input.roles,
      } satisfies UserRequest),
    });
    if (result.kind !== "success") return { status: "failure" };
    if (!result.response.ok) return classifySaveFailure(result.response);
    const user = parseApiResponse(
      method === "POST" ? zCreateUserResponse : zReplaceUserResponse,
      await result.response.json(),
    );
    return user === null ? { status: "failure" } : { status: "success", user };
  } catch {
    return { status: "failure" };
  }
}

export function createUser(request: ApiRequest, input: UserInput): Promise<SaveUserResult> {
  return saveUser(request, "/api/users", "POST", input);
}

export function updateUser(
  request: ApiRequest,
  id: string,
  input: UserInput,
): Promise<SaveUserResult> {
  return saveUser(request, `/api/users/${encodeURIComponent(id)}`, "PUT", input);
}

export async function deleteUser(request: ApiRequest, id: string): Promise<DeleteUserResult> {
  try {
    const result = await request(`/api/users/${encodeURIComponent(id)}`, { method: "DELETE" });
    if (result.kind !== "success") return "failure";
    if (result.response.status === 204) return "deleted";
    if (result.response.status !== 409) return "failure";
    const payload = await parseApiError(result.response);
    if (payload?.code === "ADMINISTRATOR_REQUIRED") return "administrator-required";
    if (payload?.code === "SELF_ADMIN_CHANGE_NOT_ALLOWED") return "self-delete";
    return "failure";
  } catch {
    return "failure";
  }
}

export type GetUserResult = { status: "success"; user: ManagerOption } | { status: "failure" };
export type UserSearchResult =
  { status: "success"; users: UserSearchOption[] } | { status: "failure" };
export type GetUserDetailsResult =
  { status: "success"; user: User } | { status: "not-found" } | { status: "failure" };

export async function getUserDetails(
  request: ApiRequest,
  id: string,
): Promise<GetUserDetailsResult> {
  try {
    const result = await request(`/api/users/${encodeURIComponent(id)}`, { method: "GET" });
    if (result.kind !== "success") return { status: "failure" };
    if (result.response.status === 404) return { status: "not-found" };
    if (!result.response.ok) return { status: "failure" };
    const user = parseApiResponse(zGetUserResponse, await result.response.json());
    return user === null ? { status: "failure" } : { status: "success", user };
  } catch {
    return { status: "failure" };
  }
}

export async function getUser(request: ApiRequest, id: string): Promise<GetUserResult> {
  const result = await getUserDetails(request, id);
  return result.status === "success"
    ? {
        status: "success",
        user: {
          id: result.user.id,
          fullName: result.user.fullName,
          email: result.user.email,
          positionId: result.user.positionId,
        },
      }
    : { status: "failure" };
}

export async function searchUsers(request: ApiRequest, query: string): Promise<UserSearchResult> {
  try {
    const parameters = new URLSearchParams({ query });
    const result = await request(`/api/users/search?${parameters.toString()}`, { method: "GET" });
    if (result.kind !== "success" || !result.response.ok) return { status: "failure" };
    const users = parseApiResponse(zSearchUsersResponse, await result.response.json());
    return users === null ? { status: "failure" } : { status: "success", users };
  } catch {
    return { status: "failure" };
  }
}

export type AdminProfileResource = { profile: AdminPersonProfileResponse; etag: string };
export type GetAdminProfileResult =
  { status: "success"; resource: AdminProfileResource } | { status: "unavailable" | "failure" };
export type SaveAdminProfileResult =
  | { status: "success"; resource: AdminProfileResource }
  | { status: "stale" | "precondition-required" | "failure" };

function adminProfileResource(
  response: Response,
  profile: AdminPersonProfileResponse | null,
): AdminProfileResource | null {
  const parsedTag = zStrongEtag.safeParse(response.headers.get("ETag"));
  return profile === null || !parsedTag.success ? null : { profile, etag: parsedTag.data };
}

export async function getAdminPersonProfile(
  request: ApiRequest,
  personId: string,
): Promise<GetAdminProfileResult> {
  try {
    const result = await request(`/api/users/${encodeURIComponent(personId)}/profile`, {
      method: "GET",
    });
    if (result.kind !== "success") return { status: "failure" };
    if (result.response.status === 404) return { status: "unavailable" };
    if (!result.response.ok) return { status: "failure" };
    const profile = parseApiResponse(zGetAdminPersonProfileResponse, await result.response.json());
    const resource = adminProfileResource(result.response, profile);
    return resource === null ? { status: "failure" } : { status: "success", resource };
  } catch {
    return { status: "failure" };
  }
}

export async function replaceAdminPersonProfile(
  request: ApiRequest,
  personId: string,
  etag: string,
  input: AdminPersonProfileRequest,
): Promise<SaveAdminProfileResult> {
  try {
    const result = await request(`/api/users/${encodeURIComponent(personId)}/profile`, {
      method: "PUT",
      headers: {
        Accept: "application/json",
        "Content-Type": "application/json",
        "If-Match": etag,
      },
      body: JSON.stringify(input),
    });
    if (result.kind !== "success") return { status: "failure" };
    if (result.response.status === 412) return { status: "stale" };
    if (result.response.status === 428) return { status: "precondition-required" };
    if (!result.response.ok) return { status: "failure" };
    const profile = parseApiResponse(
      zReplaceAdminPersonProfileResponse,
      await result.response.json(),
    );
    const resource = adminProfileResource(result.response, profile);
    return resource === null ? { status: "failure" } : { status: "success", resource };
  } catch {
    return { status: "failure" };
  }
}

export async function replaceAdminProfilePhoto(
  request: ApiRequest,
  personId: string,
  photo: File,
): Promise<boolean> {
  const body = new FormData();
  body.append("photo", photo);
  try {
    const result = await request(`/api/users/${encodeURIComponent(personId)}/profile/photo`, {
      method: "PUT",
      body,
    });
    return result.kind === "success" && result.response.status === 204;
  } catch {
    return false;
  }
}

export async function deleteAdminProfilePhoto(
  request: ApiRequest,
  personId: string,
): Promise<boolean> {
  try {
    const result = await request(`/api/users/${encodeURIComponent(personId)}/profile/photo`, {
      method: "DELETE",
    });
    return result.kind === "success" && result.response.status === 204;
  } catch {
    return false;
  }
}
