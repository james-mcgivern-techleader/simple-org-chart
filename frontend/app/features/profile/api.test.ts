import { describe, expect, it, vi } from "vitest";

import type { ApiRequest, ApiRequestResult } from "../../auth/session";
import { loadProfile, saveProfile } from "./api";
import type { UserProfileRequest } from "../../api/generated/types.gen";
import { emptyProfileDocument } from "./test-profile-document";

const profile = {
  id: "018f09e0-7c21-7a12-9c4e-1f41d80e147b",
  fullName: "Ada Lovelace",
  email: "ada@example.com",
  positionId: "018f09e0-7c21-7a12-9c4e-1f41d80e147c",
  managerPositionId: "018f09e0-7c21-7a12-9c4e-1f41d80e147d",
  teamId: "018f09e0-7c21-7a12-9c4e-1f41d80e147e",
  jobRoleId: "018f09e0-7c21-7a12-9c4e-1f41d80e147f",
  supplierName: "External Partners Ltd",
  roles: ["USER"],
  profile: emptyProfileDocument,
} as const;
const input = {
  fullName: profile.fullName,
  managerPositionId: profile.managerPositionId,
  teamId: profile.teamId,
  jobRoleId: profile.jobRoleId,
  supplierName: "  External Partners Ltd  ",
} satisfies UserProfileRequest;

function result(payload: unknown, status = 200): ApiRequestResult {
  return { kind: "success", response: new Response(JSON.stringify(payload), { status }) };
}

describe("profile API position contract", () => {
  it("loads resolved profile structure", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(result(profile));
    await expect(loadProfile(request)).resolves.toEqual({ status: "success", profile });
    expect(request).toHaveBeenCalledWith("/api/profile");
  });

  it("submits a manager position ID and normalized supplier", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(result(profile));
    await expect(saveProfile(request, input)).resolves.toEqual({ status: "success", profile });
    expect(request).toHaveBeenCalledWith("/api/profile", {
      method: "PUT",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        ...input,
        supplierName: "External Partners Ltd",
      } satisfies UserProfileRequest),
    });
    expect(JSON.parse(String(request.mock.calls[0][1]?.body))).not.toHaveProperty("managerId");
  });

  it("preserves reporting-cycle conflicts and keeps other failures generic", async () => {
    const cycle = vi.fn<ApiRequest>().mockResolvedValue(
      result(
        {
          code: "REPORTING_CYCLE",
          message: "detail",
          path: "/api/profile",
          status: 409,
          future: true,
        },
        409,
      ),
    );
    await expect(saveProfile(cycle, input)).resolves.toEqual({ status: "reporting-cycle" });
    for (const response of [
      result({ code: "UNKNOWN" }, 409),
      { kind: "access-denied" } as ApiRequestResult,
      result({ ...profile, fullName: 42 }),
    ]) {
      await expect(
        saveProfile(vi.fn<ApiRequest>().mockResolvedValue(response), input),
      ).resolves.toEqual({ status: "failure" });
    }
  });

  it("rejects malformed profile data and local normalization errors safely", async () => {
    const malformed = vi
      .fn<ApiRequest>()
      .mockResolvedValue(result({ ...profile, positionId: "bad" }));
    await expect(loadProfile(malformed)).resolves.toEqual({ status: "failure" });
    const request = vi.fn<ApiRequest>().mockResolvedValue(result(profile));
    await expect(
      saveProfile(request, { ...input, supplierName: ` ${"x".repeat(201)} ` }),
    ).resolves.toEqual({ status: "failure" });
    expect(request).not.toHaveBeenCalled();
  });
});

it("accepts and strips additions on profile loads and saves", async () => {
  await expect(
    loadProfile(vi.fn<ApiRequest>().mockResolvedValue(result({ ...profile, future: true }))),
  ).resolves.toEqual({ status: "success", profile });
  await expect(
    saveProfile(vi.fn<ApiRequest>().mockResolvedValue(result({ ...profile, future: true })), input),
  ).resolves.toEqual({ status: "success", profile });
});

it("does not submit an unselected job role from form state", async () => {
  const request = vi.fn<ApiRequest>().mockResolvedValue(result(profile));
  await expect(saveProfile(request, { ...input, jobRoleId: null })).resolves.toEqual({
    status: "failure",
  });
  expect(request).not.toHaveBeenCalled();
});

it("does not classify a malformed reporting cycle error", async () => {
  await expect(
    saveProfile(
      vi.fn<ApiRequest>().mockResolvedValue(result({ code: "REPORTING_CYCLE" }, 409)),
      input,
    ),
  ).resolves.toEqual({ status: "failure" });
});
