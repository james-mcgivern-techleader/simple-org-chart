import { describe, expect, it, vi } from "vitest";

import type { ApiRequest, ApiRequestResult } from "../../auth/session";
import { loadOrganisationHealth } from "./api";

const health = {
  overview: {
    totalPositions: 0, occupiedPositions: 0, vacantPositions: 0, vacancyRate: 0,
    totalPeople: 0,
    contractorCount: 0,
    totalTeams: 0,
    teamSizes: [],
    structure: {
      managerCount: 0,
      averageManagerSpan: 0,
      maximumManagerSpan: 0,
      averageReportingDepth: 0,
      maximumReportingDepth: 0,
    },
  },
};

function jsonResult(payload: unknown, status = 200): ApiRequestResult {
  return {
    kind: "success",
    response: new Response(JSON.stringify(payload), {
      status,
      headers: { "Content-Type": "application/json" },
    }),
  };
}

describe("organisation health API", () => {
  it("loads and decodes the health snapshot from the exact endpoint", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(jsonResult(health));

    await expect(loadOrganisationHealth(request)).resolves.toEqual({ status: "success", health });
    expect(request).toHaveBeenCalledWith("/api/organisation-health");
  });

  it.each([
    ["anonymous", async () => ({ kind: "anonymous" }) as ApiRequestResult],
    ["access denied", async () => ({ kind: "access-denied" }) as ApiRequestResult],
    ["non-OK", async () => jsonResult({}, 500)],
    ["rejected", async () => { throw new Error("network"); }],
    ["invalid JSON", async () => ({ kind: "success", response: new Response("not json") }) as ApiRequestResult],
    ["malformed response", async () => jsonResult({ overview: { totalPeople: 1 } })],
  ])("returns a safe failure for a %s response", async (_label, request) => {
    await expect(loadOrganisationHealth(request)).resolves.toEqual({ status: "failure" });
  });
});
