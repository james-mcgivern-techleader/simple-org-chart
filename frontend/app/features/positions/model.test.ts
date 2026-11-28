import { zPositionResponse, zListPositionsResponse } from "../../api/generated/zod.gen";
import { parseApiResponse } from "../../api/parse-response";
import { describe, expect, it } from "vitest";

import { isUuid, toPositionOption } from "./model";

const ids = {
  position: "018f09e0-7c21-7a12-9c4e-1f41d80e147b",
  manager: "018f09e0-7c21-7a12-9c4e-1f41d80e147c",
  team: "018f09e0-7c21-7a12-9c4e-1f41d80e147d",
  role: "018f09e0-7c21-7a12-9c4e-1f41d80e147e",
  user: "018f09e0-7c21-7a12-9c4e-1f41d80e147f",
} as const;

const occupied = {
  id: ids.position,
  managerPositionId: ids.manager,
  teamId: ids.team,
  jobRoleId: ids.role,
  occupant: { id: ids.user, fullName: "Ada Lovelace", email: "ada@example.com" },
};

describe("position model", () => {
  it("decodes occupied and vacant position contracts", () => {
    expect(parseApiResponse(zPositionResponse, occupied)).toEqual(occupied);
    expect(
      parseApiResponse(zPositionResponse, {
        ...occupied,
        occupant: null,
        managerPositionId: null,
        teamId: null,
      }),
    ).toEqual({ ...occupied, occupant: null, managerPositionId: null, teamId: null });
    expect(
      parseApiResponse(zListPositionsResponse, [
        occupied,
        { ...occupied, id: ids.manager, occupant: null },
      ]),
    ).toHaveLength(2);
  });

  it.each([
    ["missing property", { ...occupied, occupant: undefined }],
    ["malformed position UUID", { ...occupied, id: "position-1" }],
    ["malformed nullable reference", { ...occupied, teamId: "team-1" }],
    ["missing required role", { ...occupied, jobRoleId: null }],
    ["malformed occupant UUID", { ...occupied, occupant: { ...occupied.occupant, id: "user-1" } }],
  ])("rejects %s", (_label, value) => {
    expect(parseApiResponse(zPositionResponse, value)).toBeNull();
  });

  it("rejects a position list atomically", () => {
    expect(
      parseApiResponse(zListPositionsResponse, [
        occupied,
        { ...occupied, managerPositionId: "not-a-uuid" },
      ]),
    ).toBeNull();
    expect(parseApiResponse(zListPositionsResponse, { positions: [occupied] })).toBeNull();
  });

  it("creates resolved picker options", () => {
    const option = toPositionOption(occupied, "Engineering Director", "Platform");
    expect(option).toEqual({
      ...occupied,
      jobRoleName: "Engineering Director",
      teamName: "Platform",
    });
  });
});

it("leaves collection identity invariants to presentation projections", () => {
  expect(parseApiResponse(zListPositionsResponse, [occupied, occupied])).toEqual([
    occupied,
    occupied,
  ]);
  expect(
    parseApiResponse(zListPositionsResponse, [occupied, { ...occupied, id: ids.manager }]),
  ).toHaveLength(2);
});

it("accepts and strips additive position and occupant fields", () => {
  expect(
    parseApiResponse(zPositionResponse, {
      ...occupied,
      future: true,
      occupant: { ...occupied.occupant, future: true },
    }),
  ).toEqual(occupied);
});

it("validates browser URL UUID values independently of API decoding", () => {
  expect(isUuid(ids.position.toUpperCase())).toBe(true);
  expect(isUuid("00000000-0000-0000-0000-000000000001")).toBe(true);
  expect(isUuid("position-1")).toBe(false);
  expect(isUuid(null)).toBe(false);
});
