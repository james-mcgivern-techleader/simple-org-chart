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
