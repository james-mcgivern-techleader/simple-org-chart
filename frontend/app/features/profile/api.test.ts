import { describe, expect, it, vi } from "vitest";

import type { ApiRequest, ApiRequestResult } from "../../auth/session";
import { loadProfile, saveProfile } from "./api";
import type { ProfileInput } from "./model";

const profile = {
  id: "user-1",
  fullName: "Ada Lovelace",
  email: "ada@example.com",
  managerId: null,
  teamId: "team-1",
  jobRoleId: null,
  supplierName: "External Partners Ltd",
  roles: ["USER"],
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

describe("profile API", () => {
  it("normalizes Unicode supplier values before profile serialization", async () => {
    const whitespace = "\t\n\u000b\f\r \u00a0\u1680\u2000\u2001\u2002\u2003\u2004\u2005\u2006\u2007\u2008\u2009\u200a\u2028\u2029\u202f\u205f\u3000\ufeff";
    for (const [supplierName, expected] of [
      [whitespace.repeat(201), null],
      [whitespace + "External\u00a0Partners" + whitespace, "External\u00a0Partners"],
      [whitespace + "x".repeat(200) + whitespace, "x".repeat(200)],
    ] as const) {
      const request = vi.fn<ApiRequest>().mockResolvedValue(jsonResult({ ...profile, supplierName: expected }));
      const input: ProfileInput = {
        fullName: profile.fullName, managerId: null, teamId: "team-1", jobRoleId: null, supplierName,
      };
      await expect(saveProfile(request, input)).resolves.toEqual({
        status: "success", profile: { ...profile, supplierName: expected },
      });
      expect(request.mock.calls).toEqual([["/api/profile", {
        method: "PUT",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ ...input, supplierName: expected }),
      }]]);
    }
  });

  it("fails safely without submitting a normalized supplier longer than 200 characters", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(jsonResult(profile));
    await expect(saveProfile(request, {
      fullName: profile.fullName, managerId: null, teamId: "team-1", jobRoleId: null,
      supplierName: "\u00a0" + "x".repeat(201) + "\ufeff",
    })).resolves.toEqual({ status: "failure" });
    expect(request).not.toHaveBeenCalled();
  });

  it("loads and decodes the authenticated profile", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(jsonResult(profile));

    await expect(loadProfile(request)).resolves.toEqual({ status: "success", profile });
    expect(request).toHaveBeenCalledWith("/api/profile");
  });

  it("saves all editable fields with a trimmed supplier name and decodes the response", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(jsonResult(profile));
    const input: ProfileInput = {
      fullName: profile.fullName,
      managerId: profile.managerId,
      teamId: profile.teamId,
      jobRoleId: profile.jobRoleId,
      supplierName: "  External Partners Ltd  ",
    };

    await expect(saveProfile(request, input)).resolves.toEqual({ status: "success", profile });
    expect(request).toHaveBeenCalledWith("/api/profile", {
      method: "PUT",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ ...input, supplierName: "External Partners Ltd" }),
    });
  });

  it("saves a blank supplier name as null", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(jsonResult({ ...profile, supplierName: null }));
    const input: ProfileInput = {
      fullName: profile.fullName,
      managerId: profile.managerId,
      teamId: profile.teamId,
      jobRoleId: profile.jobRoleId,
      supplierName: "   ",
    };

    await expect(saveProfile(request, input)).resolves.toEqual({
      status: "success",
      profile: { ...profile, supplierName: null },
    });
    expect(request).toHaveBeenCalledWith("/api/profile", {
      method: "PUT",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ ...input, supplierName: null }),
    });
  });

  it("preserves a reporting-cycle response from a profile save", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(jsonResult({
      code: "REPORTING_CYCLE",
      message: "untrusted server copy",
    }, 409));

    await expect(saveProfile(request, {
      fullName: profile.fullName,
      managerId: "manager-1",
      teamId: profile.teamId,
      jobRoleId: profile.jobRoleId,
      supplierName: profile.supplierName,
    })).resolves.toEqual({ status: "reporting-cycle" });
  });

  it("keeps malformed, unknown, and network profile save failures generic", async () => {
    const input: ProfileInput = {
      fullName: profile.fullName,
      managerId: "manager-1",
      teamId: profile.teamId,
      jobRoleId: profile.jobRoleId,
      supplierName: profile.supplierName,
    };
    for (const response of [
      jsonResult({ code: "UNKNOWN", message: "reporting cycle" }, 409),
      { kind: "success", response: new Response("not json", { status: 409 }) } as ApiRequestResult,
      { kind: "access-denied" } as ApiRequestResult,
    ]) {
      const request = vi.fn<ApiRequest>().mockResolvedValue(response);
      await expect(saveProfile(request, input)).resolves.toEqual({ status: "failure" });
    }

    await expect(saveProfile(async () => {
      throw new Error("network");
    }, input)).resolves.toEqual({ status: "failure" });
  });

  it.each([
    ["anonymous request", async () => ({ kind: "anonymous" }) as ApiRequestResult],
    ["access-denied request", async () => ({ kind: "access-denied" }) as ApiRequestResult],
    ["non-OK response", async () => jsonResult({}, 500)],
    ["malformed response", async () => jsonResult({ id: profile.id })],
    ["invalid JSON", async () => ({ kind: "success", response: new Response("not json") }) as ApiRequestResult],
    ["rejected request", async () => Promise.reject(new Error("private detail"))],
  ])("returns a safe failure for a %s", async (_label, implementation) => {
    await expect(loadProfile(implementation)).resolves.toEqual({ status: "failure" });
  });
});
