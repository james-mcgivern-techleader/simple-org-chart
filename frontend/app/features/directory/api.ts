import {
  zGetDirectoryPersonResponse,
  zListDirectoryDirectReportsResponse,
  zListDirectoryPeersResponse,
  zListDirectoryPeopleResponse,
} from "../../api/generated/zod.gen";
import { parseApiResponse } from "../../api/parse-response";
import type { ApiRequest } from "../../auth/session";
import type { DirectoryPersonDetail } from "../../api/generated/types.gen";
import type { DirectoryPageData, DirectoryQuery } from "./model";

export type DirectoryListResult =
  { status: "success"; page: DirectoryPageData } | { status: "failure" };

export async function listDirectoryPeople(
  request: ApiRequest,
  query: DirectoryQuery,
): Promise<DirectoryListResult> {
  try {
    const parameters = new URLSearchParams({
      query: query.query,
      page: String(query.page),
      size: String(query.size),
    });
    const result = await request(`/api/directory/people?${parameters.toString()}`, {
      method: "GET",
    });
    if (result.kind !== "success" || !result.response.ok) return { status: "failure" };
    const page = parseApiResponse(zListDirectoryPeopleResponse, await result.response.json());
    return page === null ? { status: "failure" } : { status: "success", page };
  } catch {
    return { status: "failure" };
  }
}

export type DirectoryPersonResult =
  | { status: "success"; detail: DirectoryPersonDetail }
  | { status: "unavailable" }
  | { status: "failure" };

export async function getDirectoryPerson(
  request: ApiRequest,
  personId: string,
): Promise<DirectoryPersonResult> {
  try {
    const result = await request(`/api/directory/people/${encodeURIComponent(personId)}`, {
      method: "GET",
    });
    if (result.kind !== "success") return { status: "failure" };
    if (result.response.status === 404) return { status: "unavailable" };
    if (!result.response.ok) return { status: "failure" };
    const detail = parseApiResponse(zGetDirectoryPersonResponse, await result.response.json());
    return detail === null ? { status: "failure" } : { status: "success", detail };
  } catch {
    return { status: "failure" };
  }
}

export type DirectoryRelationshipKind = "direct-reports" | "peers";

export async function listDirectoryRelationships(
  request: ApiRequest,
  kind: DirectoryRelationshipKind,
  personId: string,
  page: number,
  size: number,
): Promise<DirectoryListResult> {
  try {
    const parameters = new URLSearchParams({ page: String(page), size: String(size) });
    const result = await request(
      `/api/directory/people/${encodeURIComponent(personId)}/${kind}?${parameters.toString()}`,
      { method: "GET" },
    );
    if (result.kind !== "success" || !result.response.ok) return { status: "failure" };
    const validator =
      kind === "direct-reports" ? zListDirectoryDirectReportsResponse : zListDirectoryPeersResponse;
    const relationshipPage = parseApiResponse(validator, await result.response.json());
    return relationshipPage === null
      ? { status: "failure" }
      : { status: "success", page: relationshipPage };
  } catch {
    return { status: "failure" };
  }
}
