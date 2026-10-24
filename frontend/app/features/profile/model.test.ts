import { describe, expect, it } from "vitest";

import { decodeProfile } from "./model";

const profile = {
  id: "user-1",
  fullName: "Ada Lovelace",
  email: "ada@example.com",
  managerId: "manager-1",
  teamId: "team-1",
  jobRoleId: "role-1",
  supplierName: "External Partners Ltd",
  roles: ["USER", "ADMIN"],
};

describe("profile model", () => {
  it("decodes a complete profile with shared roles and catalogue identifiers", () => {
    expect(decodeProfile(profile)).toEqual(profile);
  });

  it("accepts nullable manager and catalogue identifiers", () => {
    const withoutReferences = {
      ...profile,
      managerId: null,
      teamId: null,
      jobRoleId: null,
    };

    expect(decodeProfile(withoutReferences)).toEqual(withoutReferences);
  });

  it("accepts a nullable supplier name", () => {
    expect(decodeProfile({ ...profile, supplierName: null })).toEqual({ ...profile, supplierName: null });
  });

  it.each([
    ["non-object", null],
    ["invalid identifier", { ...profile, id: 42 }],
    ["invalid nullable reference", { ...profile, teamId: 42 }],
    ["missing supplier name", { ...profile, supplierName: undefined }],
    ["numeric supplier name", { ...profile, supplierName: 42 }],
    ["overlong supplier name", { ...profile, supplierName: "x".repeat(201) }],
    ["invalid role", { ...profile, roles: ["OWNER"] }],
    ["non-array roles", { ...profile, roles: "USER" }],
  ])("rejects a malformed profile with %s", (_label, value) => {
    expect(decodeProfile(value)).toBeNull();
  });
});
