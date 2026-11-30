import { describe, expect, it, vi } from "vitest";

import type { OwnerProfileResponse } from "../../api/generated/types.gen";
import type { ApiRequest, ApiRequestResult } from "../../auth/session";
import { loadProfile, removeProfilePhoto, saveProfile, uploadProfilePhoto } from "./api";
import {
  emptyProfileDocument,
  populatedProfileDocument,
  profileIds,
} from "./test-profile-document";
import { toProfileDraft, type ProfileDraft } from "./model";

const profileEtag = '"profile-aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"';

const profile: OwnerProfileResponse = {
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
};
const input = {
  fullName: profile.fullName,
  managerPositionId: profile.managerPositionId,
  teamId: profile.teamId,
  jobRoleId: profile.jobRoleId,
  supplierName: "  External Partners Ltd  ",
  etag: profileEtag,
  profile: { standard: {}, customValues: [], hiddenDefinitionIds: [] },
} satisfies ProfileDraft;

function result(
  payload: unknown,
  status = 200,
  headers: HeadersInit = status >= 200 && status < 300 ? { ETag: profileEtag } : {},
): ApiRequestResult {
  return {
    kind: "success",
    response: new Response(JSON.stringify(payload), { status, headers }),
  };
}

describe("profile API position contract", () => {
  it("loads resolved profile structure", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(result(profile));
    await expect(loadProfile(request)).resolves.toEqual({
      status: "success",
      resource: { profile, etag: profileEtag },
    });
    expect(request).toHaveBeenCalledWith("/api/profile");
  });

  it("submits a manager position ID and normalized supplier", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(result(profile));
    await expect(saveProfile(request, input)).resolves.toEqual({
      status: "success",
      resource: { profile, etag: profileEtag },
    });
    expect(request).toHaveBeenCalledWith("/api/profile", {
      method: "PUT",
      headers: {
        Accept: "application/json",
        "Content-Type": "application/json",
        "If-Match": profileEtag,
      },
      body: expect.any(String),
    });
    expect(JSON.parse(String(request.mock.calls[0][1]?.body))).toEqual({
      fullName: input.fullName,
      managerPositionId: input.managerPositionId,
      teamId: input.teamId,
      jobRoleId: input.jobRoleId,
      supplierName: "External Partners Ltd",
      profile: input.profile,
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
  ).resolves.toEqual({ status: "success", resource: { profile, etag: profileEtag } });
  await expect(
    saveProfile(vi.fn<ApiRequest>().mockResolvedValue(result({ ...profile, future: true })), input),
  ).resolves.toEqual({ status: "success", resource: { profile, etag: profileEtag } });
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

describe("directory profile document API", () => {
  const etag = profileEtag;
  const enrichedProfile = { ...profile, profile: populatedProfileDocument };

  it("loads a generated-contract profile only with its strong response ETag", async () => {
    const request = vi
      .fn<ApiRequest>()
      .mockResolvedValue(result(enrichedProfile, 200, { ETag: etag }));

    await expect(loadProfile(request)).resolves.toEqual({
      status: "success",
      resource: { profile: enrichedProfile, etag },
    });
    const invalidHeaders: HeadersInit[] = [{}, { ETag: "weak" }];
    for (const headers of invalidHeaders) {
      await expect(
        loadProfile(vi.fn<ApiRequest>().mockResolvedValue(result(enrichedProfile, 200, headers))),
      ).resolves.toEqual({ status: "failure" });
    }
  });

  it("sends one typed atomic replacement with If-Match and canonical decimals", async () => {
    const request = vi
      .fn<ApiRequest>()
      .mockResolvedValue(result(enrichedProfile, 200, { ETag: etag }));
    const draft = {
      ...input,
      etag,
      profile: {
        standard: JSON.parse(
          JSON.stringify(toProfileDraft(enrichedProfile, etag).profile.standard),
        ),
        customValues: [
          { definitionId: profileIds.decimal, type: "DECIMAL" as const, value: "001.2300" },
          { definitionId: profileIds.boolean, type: "BOOLEAN" as const, value: false },
          {
            definitionId: profileIds.multi,
            type: "MULTI_SELECT" as const,
            optionIds: [profileIds.firstOption],
          },
        ],
        hiddenDefinitionIds: [profileIds.boolean],
      },
    };

    await expect(saveProfile(request, draft)).resolves.toEqual({
      status: "success",
      resource: { profile: enrichedProfile, etag },
    });
    expect(request).toHaveBeenCalledWith("/api/profile", {
      method: "PUT",
      headers: {
        Accept: "application/json",
        "Content-Type": "application/json",
        "If-Match": etag,
      },
      body: expect.any(String),
    });
    expect(JSON.parse(String(request.mock.calls[0][1]?.body))).toEqual({
      fullName: input.fullName,
      managerPositionId: input.managerPositionId,
      teamId: input.teamId,
      jobRoleId: input.jobRoleId,
      supplierName: "External Partners Ltd",
      profile: {
        standard: toProfileDraft(enrichedProfile, etag).profile.standard,
        customValues: [
          { definitionId: profileIds.decimal, type: "DECIMAL", value: "1.23" },
          { definitionId: profileIds.boolean, type: "BOOLEAN", value: false },
          {
            definitionId: profileIds.multi,
            type: "MULTI_SELECT",
            optionIds: [profileIds.firstOption],
          },
        ],
        hiddenDefinitionIds: [profileIds.boolean],
      },
    });
  });

  it.each([
    [412, "PROFILE_STALE", "stale"],
    [428, "PROFILE_PRECONDITION_REQUIRED", "precondition-required"],
  ] as const)("classifies %s %s without retrying", async (status, code, expected) => {
    const request = vi
      .fn<ApiRequest>()
      .mockResolvedValue(result({ status, code, message: "safe", path: "/api/profile" }, status));
    const draft = {
      ...input,
      etag,
      profile: { standard: {}, customValues: [], hiddenDefinitionIds: [] },
    };
    await expect(saveProfile(request, draft)).resolves.toEqual({ status: expected });
    expect(request).toHaveBeenCalledOnce();
  });

  it("uploads exact multipart photo data and removes the photo separately", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue({
      kind: "success",
      response: new Response(null, { status: 204 }),
    });
    const photo = new File([new Uint8Array([1, 2, 3])], "avatar.png", {
      type: "image/png",
    });

    await expect(uploadProfilePhoto(request, photo)).resolves.toEqual({ status: "success" });
    const upload = request.mock.calls[0];
    expect(upload[0]).toBe("/api/profile/photo");
    expect(upload[1]).toMatchObject({ method: "PUT" });
    expect(upload[1]?.headers).toBeUndefined();
    const body = upload[1]?.body as FormData;
    expect(body.get("photo")).toBe(photo);

    await expect(removeProfilePhoto(request)).resolves.toEqual({ status: "success" });
    expect(request.mock.calls[1]).toEqual(["/api/profile/photo", { method: "DELETE" }]);
  });
});
