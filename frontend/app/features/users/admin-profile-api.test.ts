import { describe, expect, it, vi } from "vitest";

import type {
  AdminPersonProfileRequest,
  AdminPersonProfileResponse,
} from "../../api/generated/types.gen";
import type { ApiRequest, ApiRequestResult } from "../../auth/session";
import {
  deleteAdminProfilePhoto,
  getAdminPersonProfile,
  replaceAdminPersonProfile,
  replaceAdminProfilePhoto,
} from "./api";

const personId = "018f09e0-7c21-7a12-9c4e-1f41d80e147b";
const response: AdminPersonProfileResponse = {
  id: personId,
  fullName: "Ada Lovelace",
  email: "ada@example.com",
  supplierName: null,
  positionId: null,
  managerPositionId: null,
  teamId: null,
  jobRoleId: null,
  userVersion: 2,
  positionVersion: null,
  profile: {
    standard: {
      preferredName: null,
      pronouns: null,
      location: "London",
      timeZone: null,
      phone: null,
      workingPattern: null,
      responsibilities: null,
      skills: [],
      expertise: [],
      links: [],
    },
    customValues: [],
    definitions: [],
    hiddenDefinitionIds: [],
    version: 4,
    photoUrl: null,
  },
};
const input: AdminPersonProfileRequest = {
  fullName: response.fullName,
  email: response.email,
  supplierName: undefined,
  profile: { standard: { location: "Paris" }, customValues: [], hiddenDefinitionIds: [] },
  archivedRemovals: [],
};

function json(payload: unknown, status = 200, etag?: string): ApiRequestResult {
  return {
    kind: "success",
    response: new Response(JSON.stringify(payload), {
      status,
      headers: etag ? { ETag: etag } : undefined,
    }),
  };
}

describe("administrator person profile API", () => {
  it("loads the complete projection only with its strong validator", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(json(response, 200, '"profile-2-0-4"'));
    await expect(getAdminPersonProfile(request, personId)).resolves.toEqual({
      status: "success",
      resource: { profile: response, etag: '"profile-2-0-4"' },
    });
    expect(request).toHaveBeenCalledWith(`/api/users/${personId}/profile`, { method: "GET" });
  });

  it("saves complete values and archive removals with If-Match", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(json(response, 200, '"profile-3-0-5"'));
    await replaceAdminPersonProfile(request, personId, '"profile-2-0-4"', input);
    expect(request).toHaveBeenCalledWith(`/api/users/${personId}/profile`, {
      method: "PUT",
      headers: {
        Accept: "application/json",
        "Content-Type": "application/json",
        "If-Match": '"profile-2-0-4"',
      },
      body: JSON.stringify(input),
    });
  });

  it("classifies a stale complete-profile draft without retrying", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(json({ code: "PROFILE_STALE" }, 412));
    await expect(
      replaceAdminPersonProfile(request, personId, '"profile-2-0-4"', input),
    ).resolves.toEqual({ status: "stale" });
    expect(request).toHaveBeenCalledTimes(1);
  });

  it("uses only the processed administrator photo endpoints", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue({
      kind: "success",
      response: new Response(null, { status: 204 }),
    });
    const file = new File(["photo"], "ada.png", { type: "image/png" });
    await expect(replaceAdminProfilePhoto(request, personId, file)).resolves.toBe(true);
    const upload = request.mock.calls[0];
    expect(upload?.[0]).toBe(`/api/users/${personId}/profile/photo`);
    expect(upload?.[1]).toMatchObject({ method: "PUT" });
    const body = upload?.[1]?.body as FormData;
    expect([...body.keys()]).toEqual(["photo"]);
    expect(body.get("photo")).toBe(file);
    await expect(deleteAdminProfilePhoto(request, personId)).resolves.toBe(true);
    expect(request).toHaveBeenLastCalledWith(`/api/users/${personId}/profile/photo`, {
      method: "DELETE",
    });
  });
});
