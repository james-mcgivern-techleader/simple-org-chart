import type { HistoryCompare, HistoryDiffChange } from "../../api/generated/types.gen";
import { historyIds as ids } from "./test-support";
export function comparisonFixture(): HistoryCompare {
  const chart = {
    rootIds: [ids.first, ids.second],
    nodes: [
      {
        id: ids.first,
        managerPositionId: null,
        jobRoleId: ids.third,
        teamId: ids.key,
        occupantId: ids.actor,
        name: "Engineer",
        occupancy: "OCCUPIED" as const,
      },
      {
        id: ids.second,
        managerPositionId: null,
        jobRoleId: ids.third,
        teamId: null,
        occupantId: null,
        name: "Engineer",
        occupancy: "VACANT" as const,
      },
    ],
    people: [
      {
        id: ids.actor,
        fullName: "Alex Before",
        email: "old@example.com",
        positionId: ids.first,
        supplierName: null,
      },
    ],
    teams: [{ id: ids.key, name: "Old team", colour: "#ffffff" }],
    jobRoles: [{ id: ids.third, name: "Engineer" }],
  };
  return {
    from: {
      requestedAt: "2026-01-01T10:00:00.123456Z",
      committedAt: "2026-01-01T10:00:00.123456Z",
      revision: 0,
    },
    to: {
      requestedAt: "2026-12-03T12:30:00.123456Z",
      committedAt: "2026-12-03T12:30:00.123456Z",
      revision: 3,
    },
    fromChart: chart,
    toChart: {
      ...structuredClone(chart),
      people: [{ ...chart.people[0], fullName: "Alex After" }],
    },
    diff: { changedNodeIds: [ids.first], changes: [diffFixture()] },
  };
}
export function diffFixture(): HistoryDiffChange {
  return {
    id: "person:name",
    subjectType: "person",
    subjectId: ids.actor,
    facetId: null,
    field: "NAME",
    previousLabel: "Alex Before",
    currentLabel: "Alex After",
    previousFacetLabel: null,
    currentFacetLabel: null,
    structural: false,
    previous: { type: "TEXT", values: ["Alex Before"], references: [] },
    current: { type: "TEXT", values: ["Alex After"], references: [] },
  };
}
