import { zListDirectoryPeopleResponse } from "../../api/generated/zod.gen";
import { parseApiResponse } from "../../api/parse-response";
import type { ApiRequest } from "../../auth/session";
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
