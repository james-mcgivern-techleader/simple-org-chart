import { zUserProfileResponse } from "../../api/generated/zod.gen";
import { parseApiResponse } from "../../api/parse-response";
import { describe, expect, it } from "vitest";

const profile = {
  id: "018f09e0-7c21-7a12-9c4e-1f41d80e147b",
  fullName: "Ada Lovelace",
  email: "ada@example.com",
  positionId: "018f09e0-7c21-7a12-9c4e-1f41d80e147c",
  managerPositionId: "018f09e0-7c21-7a12-9c4e-1f41d80e147d",
  teamId: "018f09e0-7c21-7a12-9c4e-1f41d80e147e",
  jobRoleId: "018f09e0-7c21-7a12-9c4e-1f41d80e147f",
  supplierName: "External Partners Ltd",
  roles: ["USER", "ADMIN"],
};

describe("profile model", () => {
  it("decodes resolved position structure and provisioned nulls", () => {
    expect(parseApiResponse(zUserProfileResponse, profile)).toEqual(profile);
    const provisioned = {
      ...profile,
      positionId: null,
      managerPositionId: null,
      teamId: null,
      jobRoleId: null,
    };
    expect(parseApiResponse(zUserProfileResponse, provisioned)).toEqual(provisioned);
  });

  it.each([
    ["missing position", { ...profile, positionId: undefined }],
    ["malformed position UUID", { ...profile, positionId: "position-1" }],
    ["malformed manager UUID", { ...profile, managerPositionId: "manager-1" }],
    ["invalid role", { ...profile, roles: ["OWNER"] }],
  ])("rejects %s", (_label, value) => {
    expect(parseApiResponse(zUserProfileResponse, value)).toBeNull();
  });
});

it("accepts and strips additive profile fields", () => {
  expect(parseApiResponse(zUserProfileResponse, { ...profile, future: true })).toEqual(profile);
});

it.each([{ roles: [] }, { roles: ["ADMIN"] }, { roles: ["USER", "USER"] }])(
  "preserves server profile roles %j",
  ({ roles }) => {
    expect(parseApiResponse(zUserProfileResponse, { ...profile, roles })).toEqual({
      ...profile,
      roles,
    });
  },
);
