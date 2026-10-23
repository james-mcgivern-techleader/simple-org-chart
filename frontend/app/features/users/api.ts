import type { ApiRequest } from "../../auth/session";
import {
  decodeManagerOption,
  decodeManagerOptions,
  type ManagerOption,
} from "./model";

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
