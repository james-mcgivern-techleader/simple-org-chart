import { describe, expect, it, vi } from "vitest";

import type { ApiRequest, ApiRequestResult } from "../../auth/session";
import { loadOrganisationHealth } from "./api";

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
    {
      positionId: ids.user,
      jobRoleName: "Director",
      occupantFullName: "Ada Lovelace",
      vacant: false,
    },
    { positionId: ids.firstRole, jobRoleName: "Lead", occupantFullName: null, vacant: true },
  ],
  positionsWithoutTeams: [
    {
      positionId: ids.user,
      jobRoleName: "Director",
      occupantFullName: "Ada Lovelace",
      vacant: false,
    },
  ],
  incompleteProfiles: [{ userId: ids.user, fullName: "Ada Lovelace" }],
  onePersonTeams: [{ teamId: ids.team, teamName: "Platform" }],
  similarJobRoles: [
    {
      firstRoleId: ids.firstRole,
      firstRoleName: "Software Engineer",
      secondRoleId: ids.secondRole,
      secondRoleName: "Software Enginer",
    },
  ],
  wideManagerSpans: [
    {
      positionId: ids.user,
      jobRoleName: "Director",
      occupantFullName: "Ada Lovelace",
      vacant: false,
      directReportCount: 11,
    },
  ],
  vacantManagers: [
    {
      positionId: ids.firstRole,
      jobRoleName: "Lead",
      occupantFullName: null,
      vacant: true,
      directReportCount: 2,
    },
  ],
};

const health = { overview };

function jsonResult(payload: unknown, status = 200): ApiRequestResult {
  return {
    kind: "success",
    response: new Response(JSON.stringify(payload), {
      status,
      headers: { "Content-Type": "application/json" },
    }),
  };
}

describe("organisation health API", () => {
  it("loads and parses the health snapshot from the exact endpoint", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(jsonResult(health));

    await expect(loadOrganisationHealth(request)).resolves.toEqual({ status: "success", health });
    expect(request).toHaveBeenCalledWith("/api/organisation-health");
  });

  it("loads the complete administrator snapshot", async () => {
    const request: ApiRequest = async () => jsonResult({ overview, attention });

    await expect(loadOrganisationHealth(request)).resolves.toEqual({
      status: "success",
      health: { overview, attention },
    });
  });

  it("accepts additive fields throughout the response", async () => {
    const extended = {
      overview: {
        ...overview,
        futureMetric: 5,
        structure: { ...overview.structure, futureMetric: 5 },
        teamSizes: overview.teamSizes.map((team) => ({ ...team, futureMetric: 5 })),
      },
      attention: {
        ...attention,
        futureCategory: [],
        rootCandidates: attention.rootCandidates.map((position) => ({
          ...position,
          futureField: true,
        })),
        positionsWithoutTeams: attention.positionsWithoutTeams.map((position) => ({
          ...position,
          futureField: true,
        })),
        incompleteProfiles: attention.incompleteProfiles.map((person) => ({
          ...person,
          futureField: true,
        })),
        onePersonTeams: attention.onePersonTeams.map((team) => ({ ...team, futureField: true })),
        similarJobRoles: attention.similarJobRoles.map((pair) => ({ ...pair, futureField: true })),
        wideManagerSpans: attention.wideManagerSpans.map((position) => ({
          ...position,
          futureField: true,
        })),
        vacantManagers: attention.vacantManagers.map((position) => ({
          ...position,
          futureField: true,
        })),
      },
      generatedAt: "2026-11-27",
    };

    await expect(loadOrganisationHealth(async () => jsonResult(extended))).resolves.toEqual({
      status: "success",
      health: { overview, attention },
    });
  });

  it.each([
    ["inconsistent position totals", { overview: { ...overview, vacantPositions: 2 } }],
    ["occupied positions exceeding people", { overview: { ...overview, totalPeople: 1 } }],
    ["contractors exceeding people", { overview: { ...overview, contractorCount: 13 } }],
    ["team count differing from the list", { overview: { ...overview, totalTeams: 2 } }],
    [
      "team membership exceeding occupied positions",
      { overview: { ...overview, teamSizes: [{ ...overview.teamSizes[0], memberCount: 20 }] } },
    ],
    [
      "manager average above maximum",
      { overview: { ...overview, structure: { ...overview.structure, averageManagerSpan: 6 } } },
    ],
    [
      "depth average above maximum",
      { overview: { ...overview, structure: { ...overview.structure, averageReportingDepth: 4 } } },
    ],
    [
      "more managers than positions",
      { overview: { ...overview, structure: { ...overview.structure, managerCount: 16 } } },
    ],
    [
      "vacancy rate with no vacancies",
      { overview: { ...overview, totalPositions: 12, vacantPositions: 0 } },
    ],
    [
      "all vacancies with a different rate",
      { overview: { ...overview, occupiedPositions: 0, vacantPositions: 15 } },
    ],
    ["vacancy rate above 100", { overview: { ...overview, vacancyRate: 101 } }],
    [
      "root count without candidates",
      { overview, attention: { ...attention, rootCandidates: [] } },
    ],
    [
      "root candidates with no additional roots",
      { overview, attention: { ...attention, additionalRootCount: 0 } },
    ],
    [
      "vacant manager with an occupant name",
      {
        overview,
        attention: {
          ...attention,
          vacantManagers: [{ ...attention.vacantManagers[0], occupantFullName: "Ada" }],
        },
      },
    ],
    [
      "occupied position in vacant managers",
      { overview, attention: { ...attention, vacantManagers: [attention.wideManagerSpans[0]] } },
    ],
    [
      "occupied position without an occupant name",
      {
        overview,
        attention: {
          ...attention,
          positionsWithoutTeams: [
            { ...attention.positionsWithoutTeams[0], occupantFullName: null },
          ],
        },
      },
    ],
    [
      "zero manager reports",
      {
        overview,
        attention: {
          ...attention,
          vacantManagers: [{ ...attention.vacantManagers[0], directReportCount: 0 }],
        },
      },
    ],
    [
      "wide manager span of exactly 10",
      {
        overview,
        attention: {
          ...attention,
          wideManagerSpans: [{ ...attention.wideManagerSpans[0], directReportCount: 10 }],
        },
      },
    ],
    [
      "duplicate team IDs",
      {
        overview: {
          ...overview,
          totalTeams: 2,
          teamSizes: [
            { ...overview.teamSizes[0], memberCount: 1 },
            { ...overview.teamSizes[0], memberCount: 1 },
          ],
        },
      },
    ],
    [
      "duplicate root positions",
      {
        overview,
        attention: {
          ...attention,
          rootCandidates: [attention.rootCandidates[0], attention.rootCandidates[0]],
        },
      },
    ],
    [
      "duplicate positions without teams",
      {
        overview,
        attention: {
          ...attention,
          positionsWithoutTeams: [
            attention.positionsWithoutTeams[0],
            attention.positionsWithoutTeams[0],
          ],
        },
      },
    ],
    [
      "duplicate wide managers",
      {
        overview,
        attention: {
          ...attention,
          wideManagerSpans: [attention.wideManagerSpans[0], attention.wideManagerSpans[0]],
        },
      },
    ],
    [
      "duplicate vacant managers",
      {
        overview,
        attention: {
          ...attention,
          vacantManagers: [attention.vacantManagers[0], attention.vacantManagers[0]],
        },
      },
    ],
    [
      "duplicate incomplete profiles",
      {
        overview,
        attention: {
          ...attention,
          incompleteProfiles: [attention.incompleteProfiles[0], attention.incompleteProfiles[0]],
        },
      },
    ],
    [
      "duplicate one-person teams",
      {
        overview,
        attention: {
          ...attention,
          onePersonTeams: [attention.onePersonTeams[0], attention.onePersonTeams[0]],
        },
      },
    ],
    [
      "uppercase team colour",
      { overview: { ...overview, teamSizes: [{ ...overview.teamSizes[0], colour: "#123ABC" }] } },
    ],
    [
      "blank server-provided name",
      { overview: { ...overview, teamSizes: [{ ...overview.teamSizes[0], teamName: "  " }] } },
    ],
  ])("trusts server-owned %s", async (_label, payload) => {
    await expect(loadOrganisationHealth(async () => jsonResult(payload))).resolves.toEqual({
      status: "success",
      health: payload,
    });
  });

  it.each([
    ["null envelope", null],
    ["array envelope", []],
    ["primitive envelope", "health"],
    ["missing overview", {}],
    ["null overview", { overview: null }],
    ["array overview", { overview: [] }],
    ["string count", { overview: { ...overview, totalPeople: "12" } }],
    ["null vacancy rate", { overview: { ...overview, vacancyRate: null } }],
    ["missing structure", { overview: { ...overview, structure: undefined } }],
    ["null structure", { overview: { ...overview, structure: null } }],
    [
      "string average",
      { overview: { ...overview, structure: { ...overview.structure, averageManagerSpan: "2" } } },
    ],
    ["object team sizes", { overview: { ...overview, teamSizes: {} } }],
    ["null team size", { overview: { ...overview, teamSizes: [null] } }],
    ["null attention", { overview, attention: null }],
    ["partial attention", { overview, attention: { additionalRootCount: 0 } }],
    ["object attention list", { overview, attention: { ...attention, rootCandidates: {} } }],
    ["null attention list", { overview, attention: { ...attention, vacantManagers: null } }],
    [
      "missing nullable occupant name",
      {
        overview,
        attention: {
          ...attention,
          vacantManagers: [{ ...attention.vacantManagers[0], occupantFullName: undefined }],
        },
      },
    ],
    [
      "number occupant name",
      {
        overview,
        attention: {
          ...attention,
          vacantManagers: [{ ...attention.vacantManagers[0], occupantFullName: 4 }],
        },
      },
    ],
    [
      "string vacancy flag",
      {
        overview,
        attention: {
          ...attention,
          vacantManagers: [{ ...attention.vacantManagers[0], vacant: "true" }],
        },
      },
    ],
    [
      "string report count",
      {
        overview,
        attention: {
          ...attention,
          wideManagerSpans: [{ ...attention.wideManagerSpans[0], directReportCount: "10" }],
        },
      },
    ],
    [
      "malformed UUID",
      { overview: { ...overview, teamSizes: [{ ...overview.teamSizes[0], teamId: "team-1" }] } },
    ],
    ["negative count", { overview: { ...overview, totalPeople: -1 } }],
    ["fractional count", { overview: { ...overview, totalTeams: 1.5 } }],
  ])("returns a safe failure for a %s", async (_label, payload) => {
    await expect(loadOrganisationHealth(async () => jsonResult(payload))).resolves.toEqual({
      status: "failure",
    });
  });

  it.each([
    ["anonymous", async () => ({ kind: "anonymous" }) as ApiRequestResult],
    ["access denied", async () => ({ kind: "access-denied" }) as ApiRequestResult],
    ["non-OK", async () => jsonResult({}, 500)],
    [
      "rejected",
      async () => {
        throw new Error("network");
      },
    ],
    [
      "invalid JSON",
      async () => ({ kind: "success", response: new Response("not json") }) as ApiRequestResult,
    ],
    ["malformed response", async () => jsonResult({ overview: { totalPeople: 1 } })],
  ])("returns a safe failure for a %s response", async (_label, request) => {
    await expect(loadOrganisationHealth(request)).resolves.toEqual({ status: "failure" });
  });
});
