import { describe, expect, it, vi } from "vitest";

import type { ApiRequest, ApiRequestResult } from "../../auth/session";
import { decodeUserTree, loadOrgChart } from "./api";

const orgChart = [{
  id: "root-1",
  fullName: "Grace Hopper",
  email: "grace@example.com",
  managerId: null,
  team: { id: "team-platform", name: "Platform", colour: "#123456" },
  jobRole: { id: "role-director", name: "Director" },
  roles: ["USER"],
  reports: [{
    id: "child-1",
    fullName: "Margaret Hamilton",
    email: "margaret@example.com",
    managerId: "root-1",
    team: null,
    jobRole: { id: "role-lead", name: "Engineering Lead" },
    roles: ["USER", "ADMIN"],
    reports: [],
  }],
}] as const;

function jsonResult(payload: unknown, status = 200): ApiRequestResult {
  return {
    kind: "success",
    response: new Response(JSON.stringify(payload), {
      status,
      headers: { "Content-Type": "application/json" },
    }),
  };
}

describe("org chart decoder", () => {
  it("recursively decodes a complete reporting forest", () => {
    expect(decodeUserTree(orgChart)).toEqual(orgChart);
    expect(decodeUserTree([])).toEqual([]);
  });

  it.each([
    ["non-array forest", { roots: orgChart }],
    ["non-object node", [null]],
    ["missing nested identity", [{ ...orgChart[0], reports: [{ ...orgChart[0].reports[0], id: 42 }] }]],
    ["malformed nested team", [{ ...orgChart[0], reports: [{ ...orgChart[0].reports[0], team: { id: "team", name: "Team" } }] }]],
    ["malformed nested job role", [{ ...orgChart[0], reports: [{ ...orgChart[0].reports[0], jobRole: { id: "role" } }] }]],
    ["empty roles", [{ ...orgChart[0], reports: [{ ...orgChart[0].reports[0], roles: [] }] }]],
    ["unknown role", [{ ...orgChart[0], reports: [{ ...orgChart[0].reports[0], roles: ["OWNER"] }] }]],
    ["non-array reports", [{ ...orgChart[0], reports: {} }]],
  ])("rejects the complete forest for a %s", (_label, value) => {
    expect(decodeUserTree(value)).toBeNull();
  });

  it.each(["blue", "#12345", "#ABCDEF", "#1234567"])(
    "rejects the complete forest for invalid team colour %s",
    (colour) => {
      expect(decodeUserTree([{
        ...orgChart[0],
        reports: [{
          ...orgChart[0].reports[0],
          team: { id: "team", name: "Team", colour },
        }],
      }])).toBeNull();
    },
  );

  it("rejects a broken nested manager relationship", () => {
    expect(decodeUserTree([{
      ...orgChart[0],
      reports: [{ ...orgChart[0].reports[0], managerId: "someone-else" }],
    }])).toBeNull();
  });

  it("rejects a root that has a manager", () => {
    expect(decodeUserTree([{ ...orgChart[0], managerId: "external-manager" }])).toBeNull();
  });
});

describe("org chart API", () => {
  it("loads and atomically decodes the reporting forest using GET", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(jsonResult(orgChart));

    await expect(loadOrgChart(request)).resolves.toEqual({
      status: "success",
      roots: orgChart,
    });
    expect(request).toHaveBeenCalledTimes(1);
    expect(request).toHaveBeenCalledWith("/api/org-chart", { method: "GET" });
  });

  it.each([
    ["anonymous result", { kind: "anonymous" } as ApiRequestResult],
    ["access-denied result", { kind: "access-denied" } as ApiRequestResult],
    ["non-OK response", jsonResult({}, 500)],
    ["invalid JSON", { kind: "success", response: new Response("invalid json") } as ApiRequestResult],
    ["malformed forest", jsonResult([{ ...orgChart[0], managerId: "external-manager" }])],
  ])("fails safely for a %s", async (_label, response) => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(response);

    await expect(loadOrgChart(request)).resolves.toEqual({ status: "failure" });
  });

  it("fails safely when the request rejects", async () => {
    const request = vi.fn<ApiRequest>().mockRejectedValue(new Error("private detail"));

    await expect(loadOrgChart(request)).resolves.toEqual({ status: "failure" });
  });
});
