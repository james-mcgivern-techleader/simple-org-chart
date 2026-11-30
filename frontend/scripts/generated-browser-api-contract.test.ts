import { describe, expect, it } from "vitest";

import {
  zCustomValueRequest,
  zGetAdminPersonProfileResponse,
  zGetDirectoryPersonResponse,
  zGetProfileResponse,
} from "../app/api/generated/zod.gen";

const personId = "80000000-0000-0000-0000-000000000001";
const positionId = "80000000-0000-0000-0000-000000000002";
const definitionId = "80000000-0000-0000-0000-000000000003";
const optionId = "80000000-0000-0000-0000-000000000004";

const emptyStandardProfile = {
  preferredName: null,
  pronouns: null,
  location: null,
  timeZone: null,
  phone: null,
  workingPattern: null,
  responsibilities: null,
  skills: [],
  expertise: [],
  links: [],
};

describe("generated browser profile and directory schemas", () => {
  it("parses representative owner, administrator and directory responses", () => {
    const owner = zGetProfileResponse.safeParse({
      id: personId,
      fullName: "Ada Lovelace",
      email: "ada@example.test",
      positionId: null,
      managerPositionId: null,
      teamId: null,
      jobRoleId: null,
      roles: ["USER"],
      supplierName: null,
      profile: {
        standard: emptyStandardProfile,
        customValues: [
          { definitionId, type: "BOOLEAN", value: true },
          { definitionId, type: "MULTI_SELECT", optionIds: [optionId] },
        ],
        definitions: [
          {
            id: definitionId,
            stableKey: "preferred_name",
            label: "Preferred name",
            helpText: null,
            displaySection: "identity",
            displayOrder: 0,
            origin: "SYSTEM",
            systemFieldShape: "SCALAR_TEXT",
            customFieldType: null,
            userHideable: true,
            hidden: false,
            version: 0,
            options: [],
          },
        ],
        hiddenDefinitionIds: [],
        version: 0,
        userVersion: 0,
        positionVersion: null,
        photoUrl: null,
      },
    });
    expect(owner.success, owner.success ? "" : JSON.stringify(owner.error.issues)).toBe(true);

    const administrator = zGetAdminPersonProfileResponse.safeParse({
      id: personId,
      fullName: "Grace Hopper",
      email: "grace@example.test",
      supplierName: null,
      positionId: null,
      managerPositionId: null,
      teamId: null,
      jobRoleId: null,
      userVersion: 0,
      positionVersion: null,
      profile: {
        standard: emptyStandardProfile,
        customValues: [{ definitionId, type: "BOOLEAN", value: false }],
        definitions: [
          {
            id: definitionId,
            stableKey: "preferred_name",
            label: "Preferred name",
            helpText: null,
            displaySection: "identity",
            displayOrder: 0,
            origin: "SYSTEM",
            systemFieldShape: "SCALAR_TEXT",
            customFieldType: null,
            active: true,
            userHideable: true,
            hiddenFromDirectory: false,
            version: 0,
            options: [],
          },
        ],
        hiddenDefinitionIds: [],
        version: 0,
        photoUrl: null,
      },
    });
    expect(
      administrator.success,
      administrator.success ? "" : JSON.stringify(administrator.error.issues),
    ).toBe(true);

    const directory = zGetDirectoryPersonResponse.safeParse({
      summary: {
        personId,
        positionId,
        fullName: "Katherine Johnson",
        friendlyName: "Katherine",
        jobRole: "Mathematician",
        team: null,
        snippet: null,
        photoUrl: `/api/directory/people/${personId}/photo`,
      },
      fields: [
        {
          definitionId,
          stableKey: "remote",
          label: "Remote",
          type: "boolean",
          value: true,
        },
        {
          definitionId,
          stableKey: "disciplines",
          label: "Disciplines",
          type: "multiSelect",
          values: [{ id: optionId, label: "Orbital mechanics" }],
        },
      ],
      managerChain: { items: [], total: 0 },
      directReports: { items: [], total: 0 },
      peers: { items: [], total: 0 },
    });
    expect(directory.success, directory.success ? "" : JSON.stringify(directory.error.issues)).toBe(
      true,
    );
  });

  it("rejects wrong boolean and multi-select request values", () => {
    expect(
      zCustomValueRequest.safeParse({
        definitionId,
        type: "BOOLEAN",
        value: "true",
      }).success,
    ).toBe(false);
    expect(
      zCustomValueRequest.safeParse({
        definitionId,
        type: "MULTI_SELECT",
        optionIds: optionId,
      }).success,
    ).toBe(false);
  });

  it("rejects an empty directory detail response", () => {
    expect(zGetDirectoryPersonResponse.safeParse({}).success).toBe(false);
  });
});
