import type { ApiRequest } from "../../auth/session";
import {
  decodeManagerOption,
  decodeManagerOptions,
  decodeUser,
  decodeUsers,
  type ManagerOption,
  type User,
  type UserInput,
} from "./model";

export type ListUsersResult =
  | { status: "success"; users: User[] }
  | { status: "failure" };

export type SaveUserResult =
  | { status: "success"; user: User }
  | { status: "failure" };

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
      body: JSON.stringify({ fullName, email, managerId, teamId, jobRoleId, roles }),
    });
    if (result.kind !== "success" || !result.response.ok) return { status: "failure" };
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

export type GetUserResult =
  | { status: "success"; user: ManagerOption }
  | { status: "failure" };

export type SearchManagersResult =
  | { status: "success"; managers: ManagerOption[] }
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

export async function searchManagers(
  request: ApiRequest,
  query: string,
): Promise<SearchManagersResult> {
  try {
    const parameters = new URLSearchParams({ query });
    const result = await request(`/api/users/search?${parameters.toString()}`, { method: "GET" });
    if (result.kind !== "success" || !result.response.ok) {
      return { status: "failure" };
    }
    const managers = decodeManagerOptions(await result.response.json());
    return managers ? { status: "success", managers } : { status: "failure" };
  } catch {
    return { status: "failure" };
  }
}
