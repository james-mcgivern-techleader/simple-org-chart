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
  totalPositions: 15,
  occupiedPositions: 12,
  vacantPositions: 3,
  vacancyRate: 20,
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
  rootCandidates: [
    { positionId: ids.user, jobRoleName: "Director", occupantFullName: "Ada Lovelace", vacant: false },
    { positionId: ids.firstRole, jobRoleName: "Lead", occupantFullName: null, vacant: true },
  ],
  positionsWithoutTeams: [{ positionId: ids.user, jobRoleName: "Director", occupantFullName: "Ada Lovelace", vacant: false }],
  incompleteProfiles: [{ userId: ids.user, fullName: "Ada Lovelace" }],
  onePersonTeams: [{ teamId: ids.team, teamName: "Platform" }],
  similarJobRoles: [{
    firstRoleId: ids.firstRole,
    firstRoleName: "Software Engineer",
    secondRoleId: ids.secondRole,
    secondRoleName: "Software Enginer",
  }],
  wideManagerSpans: [{ positionId: ids.user, jobRoleName: "Director", occupantFullName: "Ada Lovelace", vacant: false, directReportCount: 11 }],
  vacantManagers: [{ positionId: ids.firstRole, jobRoleName: "Lead", occupantFullName: null, vacant: true, directReportCount: 2 }],
};

describe("organisation health model", () => {
  it("decodes a complete overview when attention is omitted", () => {
    expect(decodeOrganisationHealth({ overview })).toEqual({ overview });
  });

  it("decodes the complete administrator response", () => {
    expect(decodeOrganisationHealth({ overview, attention })).toEqual({ overview, attention });
  });

  it.each([
    ["root count without candidates", { overview, attention: { ...attention, rootCandidates: [] } }],
    ["average above maximum", { overview: { ...overview, structure: { ...overview.structure, averageManagerSpan: 6 } } }],
    ["more managers than positions", { overview: { ...overview, structure: { ...overview.structure, managerCount: 16 } } }],
    ["vacancy rate with no vacancies", { overview: { ...overview, totalPositions: 12, vacantPositions: 0 } }],
    ["unknown position field", { overview, attention: { ...attention, rootCandidates: [{ ...attention.rootCandidates[0], userId: ids.user }, attention.rootCandidates[1]] } }],
    ["missing vacancy display", { overview, attention: { ...attention, vacantManagers: [{ ...attention.vacantManagers[0], occupantFullName: undefined }] } }],
    ["explicit undefined attention", { overview, attention: undefined }],
    ["unknown overview field", { overview: { ...overview, surprise: 1 } }],
    ["unknown envelope field", { overview, surprise: 1 }],
    ["unknown structure field", { overview: { ...overview, structure: { ...overview.structure, surprise: 1 } } }],
    ["missing vacant managers", { overview, attention: { ...attention, vacantManagers: undefined } }],
    ["contradictory vacancy", { overview, attention: { ...attention, vacantManagers: [{ ...attention.vacantManagers[0], occupantFullName: "Ada" }] } }],
    ["occupied vacant manager", { overview, attention: { ...attention, vacantManagers: [{ ...attention.wideManagerSpans[0] }] } }],
    ["zero manager reports", { overview, attention: { ...attention, vacantManagers: [{ ...attention.vacantManagers[0], directReportCount: 0 }] } }],
    ["duplicate position", { overview, attention: { ...attention, rootCandidates: [attention.rootCandidates[0], attention.rootCandidates[0]] } }],
    ["contradictory position totals", { overview: { ...overview, vacantPositions: 2 } }],
    ["missing vacancy rate", { overview: { ...overview, vacancyRate: undefined } }],
    ["non-finite vacancy rate", { overview: { ...overview, vacancyRate: Infinity } }],
    ["excessive vacancy rate", { overview: { ...overview, vacancyRate: 101 } }],
    ["fractional positions", { overview: { ...overview, totalPositions: 1.5 } }],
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
