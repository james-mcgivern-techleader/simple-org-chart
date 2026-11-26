import { describe, expect, it, vi } from "vitest";

import type { ApiRequest, ApiRequestResult } from "../../auth/session";
import {
  decodeFocusedTeamForest,
  decodeFocusedPositionTree,
  decodeReportsByPositionId,
  decodePositionTree,
  loadFocusedTeamOrgChart,
  loadFocusedUserOrgChart,
  loadFullOrgChart,
  loadOrgChart,
  loadReportsByPositionId,
} from "./api";

const orgChart = [{
  id: "00000000-0000-0000-0000-000000000011",
  occupancy: "OCCUPIED",
  occupant: {
    id: "00000000-0000-0000-0000-000000000011",
    fullName: "Grace Hopper",
    email: "grace@example.com",
    supplierName: "External Partners Ltd",
    roles: ["USER"],
  },
  managerPositionId: null,
  team: { id: "00000000-0000-0000-0000-000000000015", name: "Platform", colour: "#123456" },
  jobRole: { id: "00000000-0000-0000-0000-000000000009", name: "Director" },
  reportCount: 1,
  reports: [{
    id: "00000000-0000-0000-0000-000000000001",
    occupancy: "OCCUPIED",
    occupant: {
      id: "00000000-0000-0000-0000-000000000001",
      fullName: "Margaret Hamilton",
      email: "margaret@example.com",
      supplierName: null,
      roles: ["USER", "ADMIN"],
    },
    managerPositionId: "00000000-0000-0000-0000-000000000011",
    team: null,
    jobRole: { id: "00000000-0000-0000-0000-000000000010", name: "Engineering Lead" },
    reportCount: 0,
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
    expect(decodePositionTree(orgChart)).toEqual(orgChart);
    expect(decodePositionTree([])).toEqual([]);
  });

  it.each([
    ["non-array forest", { roots: orgChart }],
    ["non-object node", [null]],
    ["missing supplier name", [{ ...orgChart[0], occupant: { ...orgChart[0].occupant, supplierName: undefined } }]],
    ["malformed supplier name", [{ ...orgChart[0], occupant: { ...orgChart[0].occupant, supplierName: 42 } }]],
    ["missing nested supplier name", [{ ...orgChart[0], reports: [{ ...orgChart[0].reports[0], occupant: { ...orgChart[0].reports[0].occupant, supplierName: undefined } }] }]],
    ["missing nested identity", [{ ...orgChart[0], reports: [{ ...orgChart[0].reports[0], id: 42 }] }]],
    ["malformed nested team", [{ ...orgChart[0], reports: [{ ...orgChart[0].reports[0], team: { id: "00000000-0000-0000-0000-000000000014", name: "Team" } }] }]],
    ["malformed nested job role", [{ ...orgChart[0], reports: [{ ...orgChart[0].reports[0], jobRole: { id: "00000000-0000-0000-0000-000000000008" } }] }]],
    ["empty roles", [{ ...orgChart[0], reports: [{ ...orgChart[0].reports[0], occupant: { ...orgChart[0].reports[0].occupant, roles: [] } }] }]],
    ["unknown role", [{ ...orgChart[0], reports: [{ ...orgChart[0].reports[0], occupant: { ...orgChart[0].reports[0].occupant, roles: ["OWNER"] } }] }]],
    ["non-array reports", [{ ...orgChart[0], reports: {} }]],
    ["missing report count", [{ ...orgChart[0], reportCount: undefined }]],
    ["negative report count", [{ ...orgChart[0], reportCount: -1 }]],
    ["fractional report count", [{ ...orgChart[0], reportCount: 1.5 }]],
    ["count smaller than loaded reports", [{ ...orgChart[0], reportCount: 0 }]],
  ])("rejects the complete forest for a %s", (_label, value) => {
    expect(decodePositionTree(value)).toBeNull();
  });

  it.each(["blue", "#12345", "#ABCDEF", "#1234567"])(
    "rejects the complete forest for invalid team colour %s",
    (colour) => {
      expect(decodePositionTree([{
        ...orgChart[0],
        reports: [{
          ...orgChart[0].reports[0],
          team: { id: "00000000-0000-0000-0000-000000000014", name: "Team", colour },
        }],
      }])).toBeNull();
    },
  );

  it("rejects a broken nested manager relationship", () => {
    expect(decodePositionTree([{
      ...orgChart[0],
      reports: [{ ...orgChart[0].reports[0], managerPositionId: "00000000-0000-0000-0000-000000000013" }],
    }])).toBeNull();
  });

  it("rejects a root that has a manager", () => {
    expect(decodePositionTree([{ ...orgChart[0], managerPositionId: "00000000-0000-0000-0000-000000000003" }])).toBeNull();
  });

  it("rejects duplicate IDs anywhere in a full forest", () => {
    expect(decodePositionTree([orgChart[0], orgChart[0]])).toBeNull();
    expect(decodePositionTree([{
      ...orgChart[0],
      reports: [{ ...orgChart[0].reports[0], id: orgChart[0].id }],
    }])).toBeNull();
  });

  it("decodes one focused root with its recursive reporting tree", () => {
    expect(decodeFocusedPositionTree(orgChart[0])).toEqual(orgChart[0]);
  });

  it.each([
    ["an array instead of an object", orgChart],
    ["a root with a manager", { ...orgChart[0], managerPositionId: "00000000-0000-0000-0000-000000000003" }],
    ["a broken nested manager relationship", {
      ...orgChart[0],
      reports: [{ ...orgChart[0].reports[0], managerPositionId: "00000000-0000-0000-0000-000000000013" }],
    }],
  ])("rejects the complete focused tree for %s", (_label, value) => {
    expect(decodeFocusedPositionTree(value)).toBeNull();
  });

  it("decodes a focused team forest whose filtered root retains an external manager", () => {
    const forest = [{
      ...orgChart[0],
      id: "00000000-0000-0000-0000-000000000016",
      managerPositionId: "00000000-0000-0000-0000-000000000003",
      reports: [{ ...orgChart[0].reports[0], managerPositionId: "00000000-0000-0000-0000-000000000016" }],
    }];

    expect(decodeFocusedTeamForest(forest)).toEqual(forest);
  });

  it("decodes shallow direct reports with unloaded descendants", () => {
    const reports = [{
      ...orgChart[0].reports[0],
      managerPositionId: "00000000-0000-0000-0000-000000000005",
      reportCount: 2,
      reports: [],
    }];

    expect(decodeReportsByPositionId(reports, "00000000-0000-0000-0000-000000000005")).toEqual(reports);
    expect(decodeReportsByPositionId([], "00000000-0000-0000-0000-000000000005")).toEqual([]);
  });

  it.each([
    ["wrong manager", [{ ...orgChart[0].reports[0], managerPositionId: "00000000-0000-0000-0000-000000000002" }]],
    ["embedded child", [{
      ...orgChart[0].reports[0],
      managerPositionId: "00000000-0000-0000-0000-000000000005",
      reportCount: 1,
      reports: [{ ...orgChart[0].reports[0], id: "00000000-0000-0000-0000-000000000007", managerPositionId: orgChart[0].reports[0].id }],
    }]],
    ["duplicate user", [
      { ...orgChart[0].reports[0], managerPositionId: "00000000-0000-0000-0000-000000000005" },
      { ...orgChart[0].reports[0], managerPositionId: "00000000-0000-0000-0000-000000000005" },
    ]],
  ])("rejects direct reports with a %s", (_label, value) => {
    expect(decodeReportsByPositionId(value, "00000000-0000-0000-0000-000000000005")).toBeNull();
  });

  it.each([
    ["object instead of array", orgChart[0]],
    ["malformed nested relationship", [{
      ...orgChart[0],
      reports: [{ ...orgChart[0].reports[0], managerPositionId: "00000000-0000-0000-0000-000000000002" }],
    }]],
    ["duplicate roots", [orgChart[0], orgChart[0]]],
    ["duplicate descendant", [{
      ...orgChart[0],
      reports: [orgChart[0].reports[0], orgChart[0].reports[0]],
    }]],
    ["malformed node", [{ ...orgChart[0], occupant: { ...orgChart[0].occupant, fullName: 42 } }]],
  ])("rejects a focused team forest with %s", (_label, value) => {
    expect(decodeFocusedTeamForest(value)).toBeNull();
  });
});

describe("org chart API", () => {
  it("loads the complete reporting forest using GET", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(jsonResult(orgChart));

    await expect(loadFullOrgChart(request)).resolves.toEqual({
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
    ["malformed forest", jsonResult([{ ...orgChart[0], managerPositionId: "00000000-0000-0000-0000-000000000003" }])],
  ])("fails the complete forest safely for a %s", async (_label, response) => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(response);

    await expect(loadFullOrgChart(request)).resolves.toEqual({ status: "failure" });
  });

  it("fails the complete forest safely when the request rejects", async () => {
    const request = vi.fn<ApiRequest>().mockRejectedValue(new Error("private detail"));

    await expect(loadFullOrgChart(request)).resolves.toEqual({ status: "failure" });
  });

  it("loads and atomically decodes the reporting forest using GET", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(jsonResult(orgChart));

    await expect(loadOrgChart(request)).resolves.toEqual({
      status: "success",
      roots: orgChart,
    });
    expect(request).toHaveBeenCalledTimes(1);
    expect(request).toHaveBeenCalledWith("/api/org-chart/default", { method: "GET" });
  });

  it.each([
    ["anonymous result", { kind: "anonymous" } as ApiRequestResult],
    ["access-denied result", { kind: "access-denied" } as ApiRequestResult],
    ["non-OK response", jsonResult({}, 500)],
    ["invalid JSON", { kind: "success", response: new Response("invalid json") } as ApiRequestResult],
    ["malformed forest", jsonResult([{ ...orgChart[0], managerPositionId: "00000000-0000-0000-0000-000000000003" }])],
  ])("fails safely for a %s", async (_label, response) => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(response);

    await expect(loadOrgChart(request)).resolves.toEqual({ status: "failure" });
  });

  it("fails safely when the request rejects", async () => {
    const request = vi.fn<ApiRequest>().mockRejectedValue(new Error("private detail"));

    await expect(loadOrgChart(request)).resolves.toEqual({ status: "failure" });
  });

  it("loads direct reports for an encoded manager ID with an abort signal", async () => {
    const reports = [{ ...orgChart[0].reports[0], managerPositionId: "00000000-0000-0000-0000-000000000006", reportCount: 2 }];
    const request = vi.fn<ApiRequest>().mockResolvedValue(jsonResult(reports));
    const controller = new AbortController();

    await expect(loadReportsByPositionId(request, "00000000-0000-0000-0000-000000000006", controller.signal)).resolves.toEqual({
      status: "success",
      roots: reports,
    });
    expect(request).toHaveBeenCalledWith(
      "/api/org-chart/positions/00000000-0000-0000-0000-000000000006/reports",
      { method: "GET", signal: controller.signal },
    );
  });

  it("accepts an empty direct-report response for a known leaf manager", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(jsonResult([]));

    await expect(loadReportsByPositionId(request, "leaf")).resolves.toEqual({
      status: "success",
      roots: [],
    });
  });

  it.each([
    ["request result", { kind: "access-denied" } as ApiRequestResult],
    ["HTTP response", jsonResult({}, 404)],
    ["JSON response", { kind: "success", response: new Response("invalid") } as ApiRequestResult],
    ["shape", jsonResult([{ ...orgChart[0].reports[0], managerPositionId: "00000000-0000-0000-0000-000000000002" }])],
  ])("fails safely for an invalid direct-report %s", async (_label, response) => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(response);

    await expect(loadReportsByPositionId(request, "00000000-0000-0000-0000-000000000005")).resolves.toEqual({ status: "failure" });
  });

  it("fails safely when the direct-report request rejects", async () => {
    const request = vi.fn<ApiRequest>().mockRejectedValue(new Error("private detail"));

    await expect(loadReportsByPositionId(request, "00000000-0000-0000-0000-000000000005")).resolves.toEqual({ status: "failure" });
  });

  it("loads a focused tree as a one-root forest and encodes the user ID", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(jsonResult(orgChart[0]));

    await expect(loadFocusedUserOrgChart(request, "user/id ?")).resolves.toEqual({
      status: "success",
      roots: [orgChart[0]],
    });
    expect(request).toHaveBeenCalledTimes(1);
    expect(request).toHaveBeenCalledWith("/api/org-chart/focused-user/user%2Fid%20%3F", { method: "GET" });
  });

  it("loads a focused team forest and encodes the team ID", async () => {
    const forest = [{ ...orgChart[0], managerPositionId: "00000000-0000-0000-0000-000000000003" }];
    const request = vi.fn<ApiRequest>().mockResolvedValue(jsonResult(forest));

    await expect(loadFocusedTeamOrgChart(request, "team/id ?")).resolves.toEqual({
      status: "success",
      roots: forest,
    });
    expect(request).toHaveBeenCalledWith(
      "/api/org-chart/focused-team/team%2Fid%20%3F",
      { method: "GET" },
    );
  });

  it.each([
    ["400 response", jsonResult({}, 400)],
    ["404 response", jsonResult({}, 404)],
    ["409 response", jsonResult({}, 409)],
    ["invalid JSON", { kind: "success", response: new Response("invalid json") } as ApiRequestResult],
    ["malformed focused tree", jsonResult({ ...orgChart[0], managerPositionId: "00000000-0000-0000-0000-000000000003" })],
  ])("fails safely for a focused %s", async (_label, response) => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(response);

    await expect(loadFocusedUserOrgChart(request, "00000000-0000-0000-0000-000000000011")).resolves.toEqual({ status: "failure" });
    await expect(loadFocusedTeamOrgChart(request, "team-1")).resolves.toEqual({ status: "failure" });
  });

  it("fails safely when focused requests reject", async () => {
    const request = vi.fn<ApiRequest>().mockRejectedValue(new Error("private detail"));

    await expect(loadFocusedUserOrgChart(request, "00000000-0000-0000-0000-000000000011")).resolves.toEqual({ status: "failure" });
    await expect(loadFocusedTeamOrgChart(request, "team-1")).resolves.toEqual({ status: "failure" });
  });
});
