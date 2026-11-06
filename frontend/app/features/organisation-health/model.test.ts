import { describe, expect, it } from "vitest";

import { decodeOrganisationHealth } from "./model";

const ids = {
  team: "00000000-0000-4000-8000-000000000001",
  user: "00000000-0000-4000-8000-000000000002",
  firstRole: "00000000-0000-4000-8000-000000000003",
  secondRole: "00000000-0000-4000-8000-000000000004",
};

const overview = {
  totalPeople: 12,
  contractorCount: 3,
  totalTeams: 1,
  teamSizes: [{ teamId: ids.team, teamName: "Platform", colour: "#123abc", memberCount: 7 }],
  structure: {
    managerCount: 4,
    averageManagerSpan: 2.25,
    maximumManagerSpan: 5,
    averageReportingDepth: 1.5,
    maximumReportingDepth: 3,
  },
};

const attention = {
  additionalRootCount: 1,
  rootCandidates: [{ userId: ids.user, fullName: "Ada Lovelace" }],
  peopleWithoutTeams: [{ userId: ids.user, fullName: "Ada Lovelace" }],
  incompleteProfiles: [{ userId: ids.user, fullName: "Ada Lovelace" }],
  onePersonTeams: [{ teamId: ids.team, teamName: "Platform" }],
  similarJobRoles: [{
    firstRoleId: ids.firstRole,
    firstRoleName: "Software Engineer",
    secondRoleId: ids.secondRole,
    secondRoleName: "Software Enginer",
  }],
  wideManagerSpans: [{ userId: ids.user, fullName: "Ada Lovelace", directReportCount: 11 }],
};

describe("organisation health model", () => {
  it("decodes a complete overview when attention is omitted", () => {
    expect(decodeOrganisationHealth({ overview })).toEqual({ overview });
  });

  it("decodes the complete administrator response", () => {
    expect(decodeOrganisationHealth({ overview, attention })).toEqual({ overview, attention });
  });

  it.each([
    ["negative count", { overview: { ...overview, totalPeople: -1 } }],
    ["fractional count", { overview: { ...overview, totalTeams: 1.5 } }],
    ["unsafe count", { overview: { ...overview, contractorCount: Number.MAX_SAFE_INTEGER + 1 } }],
    ["negative average", { overview: { ...overview, structure: { ...overview.structure, averageManagerSpan: -0.1 } } }],
    ["non-finite average", { overview: { ...overview, structure: { ...overview.structure, averageReportingDepth: Infinity } } }],
    ["invalid colour", { overview: { ...overview, teamSizes: [{ ...overview.teamSizes[0], colour: "#123ABC" }] } }],
    ["malformed id", { overview: { ...overview, teamSizes: [{ ...overview.teamSizes[0], teamId: "team-1" }] } }],
    ["blank name", { overview: { ...overview, teamSizes: [{ ...overview.teamSizes[0], teamName: "  " }] } }],
    ["missing structure", { overview: { ...overview, structure: undefined } }],
    ["duplicate team id", { overview: { ...overview, teamSizes: [overview.teamSizes[0], { ...overview.teamSizes[0] }] } }],
    ["partial attention", { overview, attention: { additionalRootCount: 0 } }],
    ["malformed person", { overview, attention: { ...attention, rootCandidates: [{ userId: ids.user, fullName: "" }] } }],
    ["malformed role pair", { overview, attention: { ...attention, similarJobRoles: [{ ...attention.similarJobRoles[0], secondRoleId: "bad" }] } }],
    ["fractional span", { overview, attention: { ...attention, wideManagerSpans: [{ ...attention.wideManagerSpans[0], directReportCount: 11.5 }] } }],
  ])("rejects a response with a %s", (_label, value) => {
    expect(decodeOrganisationHealth(value)).toBeNull();
  });
});
