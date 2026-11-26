import { describe, expect, it } from "vitest";

import { decodeProfile } from "./model";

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
    expect(decodeProfile(profile)).toEqual(profile);
    const provisioned = {
      ...profile, positionId: null, managerPositionId: null, teamId: null, jobRoleId: null,
    };
    expect(decodeProfile(provisioned)).toEqual(provisioned);
  });

  it.each([
    ["legacy manager", { ...profile, managerId: profile.managerPositionId }],
    ["unknown property", { ...profile, unrelated: true }],
    ["missing position", { ...profile, positionId: undefined }],
    ["malformed position UUID", { ...profile, positionId: "position-1" }],
    ["malformed manager UUID", { ...profile, managerPositionId: "manager-1" }],
    ["invalid role", { ...profile, roles: ["OWNER"] }],
    ["missing USER role", { ...profile, roles: ["ADMIN"] }],
    ["duplicate role", { ...profile, roles: ["USER", "USER"] }],
    ["empty roles", { ...profile, roles: [] }],
  ])("rejects %s", (_label, value) => {
    expect(decodeProfile(value)).toBeNull();
  });
});
