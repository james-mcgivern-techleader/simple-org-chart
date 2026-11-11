import type { ApiRequest } from "../../auth/session";
import {
  decodeManagerOption,
  decodeUser,
  decodeUserPage,
  decodeUserSearchOptions,
  normalizeSupplierName,
  type ManagerOption,
  type User,
  type UserInput,
  type UserPage,
  type UserPageQuery,
  type UserSearchOption,
} from "./model";

export type ListUsersResult =
  | { status: "success"; page: UserPage }
  | { status: "failure" };

export type SaveUserResult =
  | { status: "success"; user: User }
  | { status: "reporting-cycle" }
  | { status: "administrator-required" }
  | { status: "self-admin-change-not-allowed" }
  | { status: "failure" };

export type DeleteUserResult =
  | "deleted"
  | "in-use"
  | "administrator-required"
  | "self-delete"
  | "failure";

async function decodeSaveFailure(response: Response): Promise<Exclude<SaveUserResult, { status: "success" }>> {
  try {
    const payload: unknown = await response.json();
    if (
      response.status !== 409 ||
      typeof payload !== "object" ||
      payload === null ||
      Array.isArray(payload) ||
      !("code" in payload)
    ) {
      return { status: "failure" };
    }

    switch (payload.code) {
      case "REPORTING_CYCLE":
        return { status: "reporting-cycle" };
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

export async function listUsers(request: ApiRequest, query: UserPageQuery): Promise<ListUsersResult> {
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
    const page = decodeUserPage(await result.response.json());
    return page ? { status: "success", page } : { status: "failure" };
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
    const { fullName, email, managerId, teamId, jobRoleId, roles } = input;
    const result = await request(path, {
      method,
      headers: { Accept: "application/json", "Content-Type": "application/json" },
      body: JSON.stringify({
        fullName,
        email,
        managerId,
        teamId,
        jobRoleId,
        supplierName: normalizeSupplierName(input.supplierName),
        roles,
      }),
    });
    if (result.kind !== "success") return { status: "failure" };
    if (!result.response.ok) {
      return decodeSaveFailure(result.response);
    }
    const user = decodeUser(await result.response.json());
    return user ? { status: "success", user } : { status: "failure" };
  } catch {
    return { status: "failure" };
  }
}

export function createUser(request: ApiRequest, input: UserInput): Promise<SaveUserResult> {
  return saveUser(request, "/api/users", "POST", input);
}

export function updateUser(request: ApiRequest, id: string, input: UserInput): Promise<SaveUserResult> {
  return saveUser(request, `/api/users/${encodeURIComponent(id)}`, "PUT", input);
}

export async function deleteUser(request: ApiRequest, id: string): Promise<DeleteUserResult> {
  try {
    const result = await request(`/api/users/${encodeURIComponent(id)}`, { method: "DELETE" });
    if (result.kind !== "success") return "failure";
    if (result.response.status === 204) return "deleted";
    if (result.response.status !== 409) return "failure";

    const payload: unknown = await result.response.json();
    if (
      typeof payload !== "object" ||
      payload === null ||
      Array.isArray(payload) ||
      !("code" in payload)
    ) {
      return "failure";
    }
    switch (payload.code) {
      case "USER_IN_USE":
        return "in-use";
      case "ADMINISTRATOR_REQUIRED":
        return "administrator-required";
      case "SELF_ADMIN_CHANGE_NOT_ALLOWED":
        return "self-delete";
      default:
        return "failure";
    }
  } catch {
    return "failure";
  }
}

export type GetUserResult =
  | { status: "success"; user: ManagerOption }
  | { status: "failure" };

export type UserSearchResult =
  | { status: "success"; users: UserSearchOption[] }
  | { status: "failure" };

export type GetUserDetailsResult =
  | { status: "success"; user: User }
  | { status: "not-found" }
  | { status: "failure" };

export async function getUser(request: ApiRequest, id: string): Promise<GetUserResult> {
  try {
    const result = await request(`/api/users/${encodeURIComponent(id)}`, { method: "GET" });
    if (result.kind !== "success" || !result.response.ok) {
      return { status: "failure" };
    }
    const user = decodeManagerOption(await result.response.json());
    return user ? { status: "success", user } : { status: "failure" };
  } catch {
    return { status: "failure" };
  }
}

export async function getUserDetails(
  request: ApiRequest,
  id: string,
): Promise<GetUserDetailsResult> {
  try {
    const result = await request(`/api/users/${encodeURIComponent(id)}`, { method: "GET" });
    if (result.kind !== "success") return { status: "failure" };
    if (result.response.status === 404) return { status: "not-found" };
    if (!result.response.ok) return { status: "failure" };
    const user = decodeUser(await result.response.json());
    return user ? { status: "success", user } : { status: "failure" };
  } catch {
    return { status: "failure" };
  }
}

export async function searchUsers(
  request: ApiRequest,
  query: string,
): Promise<UserSearchResult> {
  try {
    const parameters = new URLSearchParams({ query });
    const result = await request(`/api/users/search?${parameters.toString()}`, { method: "GET" });
    if (result.kind !== "success" || !result.response.ok) {
      return { status: "failure" };
    }
    const users = decodeUserSearchOptions(await result.response.json());
    return users ? { status: "success", users } : { status: "failure" };
  } catch {
    return { status: "failure" };
  }
}
