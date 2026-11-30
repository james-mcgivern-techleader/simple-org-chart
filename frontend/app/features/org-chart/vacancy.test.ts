import { describe, expect, it } from "vitest";
import {
  zGetDefaultOrgChartResponse,
  zListOrgChartReportsResponse,
} from "../../api/generated/zod.gen";
import {
  flattenOrgChart,
  mergeDirectReports,
  projectPositionForest,
  projectDirectReports,
} from "./model";
const rootId = "10000000-0000-7000-8000-000000000001";
const childId = "10000000-0000-7000-8000-000000000002";
const vacancy = {
  id: rootId,
  managerPositionId: null,
  occupancy: "VACANT" as const,
  occupant: null,
  jobRole: { id: "20000000-0000-7000-8000-000000000001", name: "Engineering Lead" },
  team: { id: "30000000-0000-7000-8000-000000000001", name: "Platform", colour: "#123456" },
  reportCount: 1,
  reports: [],
};
const occupied = {
  ...vacancy,
  id: childId,
  managerPositionId: rootId,
  occupancy: "OCCUPIED" as const,
  occupant: {
    id: "40000000-0000-7000-8000-000000000001",
    fullName: "Ada Lovelace",
    email: "ada@example.com",
    supplierName: null,
  },
  reportCount: 0,
};
const transportOccupied = {
  ...occupied,
  occupant: {
    id: occupied.occupant.id,
    fullName: occupied.occupant.fullName,
    email: occupied.occupant.email,
  },
};
describe("position chart contract", () => {
  it("atomically rejects a mixed batch that reuses an existing occupant", () => {
    const root = { ...occupied, id: rootId, managerPositionId: null, reportCount: 2 };
    const graph = flattenOrgChart([root]);
    const before = structuredClone(graph);
    const valid = {
      ...vacancy,
      id: "10000000-0000-7000-8000-000000000003",
      managerPositionId: rootId,
    };
    expect(() => mergeDirectReports(graph, rootId, [valid, occupied])).toThrow(
      /duplicate occupant/,
    );
    expect(graph).toEqual(before);
  });

  it("atomically rejects duplicate occupants within one incoming batch", () => {
    const graph = flattenOrgChart([vacancy]);
    const before = structuredClone(graph);
    expect(() =>
      mergeDirectReports(graph, rootId, [
        occupied,
        {
          ...occupied,
          id: "10000000-0000-7000-8000-000000000003",
        },
      ]),
    ).toThrow(/duplicate occupant/);
    expect(graph).toEqual(before);
  });

  it("rejects an occupant already added through a different progressive branch", () => {
    const otherId = "10000000-0000-7000-8000-000000000003";
    const graph = mergeDirectReports(
      flattenOrgChart([vacancy, { ...vacancy, id: otherId }]),
      rootId,
      [occupied],
    );
    const before = structuredClone(graph);
    const valid = {
      ...vacancy,
      id: "10000000-0000-7000-8000-000000000004",
      managerPositionId: otherId,
    };
    const duplicate = {
      ...occupied,
      id: "10000000-0000-7000-8000-000000000005",
      managerPositionId: otherId,
    };
    expect(() => mergeDirectReports(graph, otherId, [valid, duplicate])).toThrow(
      /duplicate occupant/,
    );
    expect(graph).toEqual(before);
  });

  it("projects a vacant manager and occupied report without losing position identities", () => {
    const roots = [{ ...vacancy, reports: [transportOccupied] }];
    expect(projectPositionForest(zGetDefaultOrgChartResponse.parse(roots), null)).toEqual([
      { ...vacancy, reports: [occupied] },
    ]);
    expect(
      projectDirectReports(zListOrgChartReportsResponse.parse([transportOccupied]), rootId),
    ).toEqual([occupied]);
  });
  it.each([
    { ...vacancy, occupancy: "OCCUPIED" },
    { ...vacancy, occupant: transportOccupied.occupant },
    { ...vacancy, reports: [{ ...transportOccupied, id: rootId }] },
  ])("rejects an unrepresentable vacancy after transport parsing", (node) => {
    const parsed = zGetDefaultOrgChartResponse.safeParse([node]);
    expect(parsed.success).toBe(true);
    expect(projectPositionForest(parsed.data!, null)).toBeNull();
  });
  it.each([
    { ...vacancy, occupancy: "UNKNOWN" },
    { ...vacancy, id: "not-a-uuid" },
    { ...vacancy, jobRole: null },
    { ...vacancy, reportCount: Number.MAX_SAFE_INTEGER + 1 },
  ])("rejects a structural vacancy error during transport parsing", (node) => {
    expect(zGetDefaultOrgChartResponse.safeParse([node]).success).toBe(false);
  });
  it("projects a vacancy despite additive server fields", () => {
    const parsed = zGetDefaultOrgChartResponse.parse([{ ...vacancy, fullName: "Legacy" }]);
    expect(projectPositionForest(parsed, null)).toEqual([vacancy]);
  });
  it("renders a vacancy as a distinct graph node and focuses its position", () => {
    const graph = flattenOrgChart([vacancy], rootId);
    expect(graph.nodes[1]).toMatchObject({
      id: rootId,
      data: { kind: "vacant", jobRoleName: "Engineering Lead", textColour: "#ffffff" },
    });
    expect(graph.nodes[1].data).not.toHaveProperty("email");
  });
  it("rejects a mixed progressive response atomically when any parent mismatches", () => {
    const graph = flattenOrgChart([vacancy]);
    const before = structuredClone(graph);
    expect(() =>
      mergeDirectReports(graph, rootId, [
        occupied,
        { ...vacancy, id: "10000000-0000-7000-8000-000000000003" },
      ]),
    ).toThrow(/managerPositionId/);
    expect(graph).toEqual(before);
    expect(mergeDirectReports(graph, rootId, [occupied]).edges.at(-1)).toMatchObject({
      source: rootId,
      target: childId,
    });
  });
});
