import type { ApiRequest } from "../../auth/session";
import { decodeOrganisationHealth, type OrganisationHealth } from "./model";

export type OrganisationHealthResult =
  | { status: "success"; health: OrganisationHealth }
  | { status: "failure" };

export async function loadOrganisationHealth(request: ApiRequest): Promise<OrganisationHealthResult> {
  try {
    const result = await request("/api/organisation-health");
    if (result.kind !== "success" || !result.response.ok) return { status: "failure" };
    const health = decodeOrganisationHealth(await result.response.json());
    return health ? { status: "success", health } : { status: "failure" };
  } catch {
    return { status: "failure" };
  }
}
