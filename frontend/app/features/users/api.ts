import type { ApiRequest } from "../../auth/session";
import {
  decodeManagerOption,
  decodeUser,
  decodeUserSearchOptions,
  decodeUsers,
  normalizeSupplierName,
  type ManagerOption,
  type User,
  type UserInput,
  type UserSearchOption,
} from "./model";

export type ListUsersResult =
  | { status: "success"; users: User[] }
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

export async function listUsers(request: ApiRequest): Promise<ListUsersResult> {
  try {
    const result = await request("/api/users", { method: "GET" });
    if (result.kind !== "success" || !result.response.ok) return { status: "failure" };
    const users = decodeUsers(await result.response.json());
    return users ? { status: "success", users } : { status: "failure" };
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
