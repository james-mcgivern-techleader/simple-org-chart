import { describe, expect, it } from "vitest";

import {
  decodePosition,
  decodePositionOption,
  decodePositions,
  toPositionOption,
} from "./model";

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
  it("decodes the exact occupied and vacant position contracts", () => {
    expect(decodePosition(occupied)).toEqual(occupied);
    expect(decodePosition({ ...occupied, occupant: null, managerPositionId: null, teamId: null }))
      .toEqual({ ...occupied, occupant: null, managerPositionId: null, teamId: null });
    expect(decodePositions([occupied, { ...occupied, id: ids.manager, occupant: null }]))
      .toHaveLength(2);
  });

  it.each([
    ["missing property", { ...occupied, occupant: undefined }],
    ["unknown property", { ...occupied, legacyManagerId: ids.user }],
    ["malformed position UUID", { ...occupied, id: "position-1" }],
    ["malformed nullable reference", { ...occupied, teamId: "team-1" }],
    ["missing required role", { ...occupied, jobRoleId: null }],
    ["malformed occupant UUID", { ...occupied, occupant: { ...occupied.occupant, id: "user-1" } }],
    ["unknown occupant property", { ...occupied, occupant: { ...occupied.occupant, positionId: ids.position } }],
  ])("rejects %s", (_label, value) => {
    expect(decodePosition(value)).toBeNull();
  });

  it("rejects a position list atomically", () => {
    expect(decodePositions([occupied, { ...occupied, managerPositionId: "not-a-uuid" }])).toBeNull();
    expect(decodePositions({ positions: [occupied] })).toBeNull();
  });

  it("creates and strictly decodes resolved picker options", () => {
    const option = toPositionOption(occupied, "Engineering Director", "Platform");
    expect(option).toEqual({ ...occupied, jobRoleName: "Engineering Director", teamName: "Platform" });
    expect(decodePositionOption(option)).toEqual(option);
    expect(decodePositionOption({ ...option, teamName: undefined })).toBeNull();
    expect(decodePositionOption({ ...option, legacyManagerId: ids.user })).toBeNull();
  });
});

it("rejects duplicate position and occupant identities before exposing a catalogue", () => {
  expect(decodePositions([occupied, occupied])).toBeNull();
  expect(decodePositions([occupied, { ...occupied, id: ids.manager }])).toBeNull();
});
