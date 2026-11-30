import { zUserProfileResponse } from "../../api/generated/zod.gen";
import { parseApiResponse } from "../../api/parse-response";
import { describe, expect, it } from "vitest";

import type { OwnerProfileResponse, UserProfileResponse } from "../../api/generated/types.gen";
import { canonicalDecimal, toProfileDraft } from "./model";
import { populatedProfileDocument, profileIds } from "./test-profile-document";

const profile: UserProfileResponse = {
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

describe("editable profile draft", () => {
  it("keeps only custom values backed by active editable definitions", () => {
    const ownerProfile: OwnerProfileResponse = {
      ...profile,
      profile: {
        ...populatedProfileDocument,
        customValues: [
          ...populatedProfileDocument.customValues,
          {
            definitionId: "40000000-0000-0000-0000-000000000001",
            type: "SHORT_TEXT" as const,
            value: "Archived value",
          },
        ],
      },
    };

    const draft = toProfileDraft(ownerProfile, '"profile-current"');

    expect(draft.etag).toBe('"profile-current"');
    expect(draft.profile.customValues).toHaveLength(10);
    expect(draft.profile.customValues.map((value) => value.definitionId)).not.toContain(
      "40000000-0000-0000-0000-000000000001",
    );
    expect(draft.profile.hiddenDefinitionIds).toEqual([profileIds.shortText]);
  });

  it.each([
    ["001.2300", "1.23"],
    ["+000", "0"],
    ["-0.000", "0"],
    [".5", "0.5"],
    ["-00012.3400", "-12.34"],
  ])("canonicalizes decimal %s as %s without binary conversion", (input, expected) => {
    expect(canonicalDecimal(input)).toBe(expected);
  });

  it.each(["", "1e3", "1.", "--1", "NaN"])("rejects non-canonicalizable decimal %s", (input) => {
    expect(canonicalDecimal(input)).toBeNull();
  });
});
