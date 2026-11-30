import { describe, expect, expectTypeOf, it } from "vitest";
import type { OrgChartResponse } from "../../api/generated/types.gen";
import {
  zGetDefaultOrgChartResponse,
  zGetFocusedPositionOrgChartResponse,
  zGetFocusedTeamOrgChartResponse,
  zListOrgChartReportsResponse,
} from "../../api/generated/zod.gen";

import {
  ORG_CHART_SYNTHETIC_ROOT_ID,
  flattenOrgChart,
  mergeDirectReports,
  projectPositionForest,
  projectFocusedPosition,
  projectDirectReports,
  type PositionTreeNode,
  type PositionOccupant,
} from "./model";

function employee(
  overrides: Partial<PositionTreeNode> &
    Partial<PositionOccupant> & { id: string; fullName: string },
): PositionTreeNode {
  return {
    id: overrides.id,
    occupancy: "OCCUPIED",
    occupant: {
      id: overrides.id,
      fullName: overrides.fullName,
      email: overrides.email ?? `${overrides.id}@example.com`,
      supplierName: overrides.supplierName ?? null,
    },
    managerPositionId: overrides.managerPositionId ?? null,
    team: overrides.team ?? null,
    jobRole: overrides.jobRole ?? { id: "role", name: "Engineer" },
    reportCount: overrides.reportCount ?? overrides.reports?.length ?? 0,
    reports: overrides.reports ?? [],
  };
}

describe("flattenOrgChart", () => {
  it("flattens multiple roots through one invisible synthetic root", () => {
    const roots = [
      employee({ id: "root-1", fullName: "Grace Hopper" }),
      employee({ id: "root-2", fullName: "Dorothy Vaughan" }),
    ];

    const graph = flattenOrgChart(roots);

    expect(graph.nodes.map((node) => node.id)).toEqual([
      ORG_CHART_SYNTHETIC_ROOT_ID,
      "root-1",
      "root-2",
    ]);
    expect(graph.nodes[0]).toMatchObject({
      id: ORG_CHART_SYNTHETIC_ROOT_ID,
      children: ["root-1", "root-2"],
      data: { kind: "synthetic" },
      style: { opacity: 0, size: [1, 1] },
    });
    expect(graph.edges).toEqual([
      {
        id: "org-chart-edge:synthetic:root-1",
        source: ORG_CHART_SYNTHETIC_ROOT_ID,
        target: "root-1",
        data: { synthetic: true },
        style: { opacity: 0 },
      },
      {
        id: "org-chart-edge:synthetic:root-2",
        source: ORG_CHART_SYNTHETIC_ROOT_ID,
        target: "root-2",
        data: { synthetic: true },
        style: { opacity: 0 },
      },
    ]);
  });

  it("creates one reporting edge per manager relationship and derives readable colours", () => {
    const root = employee({
      id: "root-1",
      fullName: "Grace Hopper",
      email: "grace@example.com",
      supplierName: "External Partners Ltd",
      team: { id: "team-1", name: "Platform", colour: "#123456" },
      jobRole: { id: "role-1", name: "Director" },
      reports: [
        employee({
          id: "child-1",
          fullName: "Margaret Hamilton",
          managerPositionId: "root-1",
        }),
      ],
    });

    const graph = flattenOrgChart([root]);

    expect(graph.edges[1]).toEqual({
      id: "org-chart-edge:root-1:child-1",
      source: "root-1",
      target: "child-1",
      data: { synthetic: false },
    });
    expect(graph.nodes[1]).toMatchObject({
      id: "root-1",
      children: ["child-1"],
      data: {
        kind: "employee",
        fullName: "Grace Hopper",
        email: "grace@example.com",
        supplierName: "External Partners Ltd",
        jobRoleName: "Director",
        cardColour: "#123456",
        textColour: "#ffffff",
        reportCount: 1,
        depth: 0,
      },
      style: { collapsed: false },
    });
    expect(graph.nodes[2]).toMatchObject({
      id: "child-1",
      children: [],
      data: {
        cardColour: "#ffffff",
        textColour: "#000000",
        reportCount: 0,
        depth: 1,
      },
      style: { collapsed: false },
    });
  });

  it("collapses every reporting manager from depth one for progressive expansion", () => {
    const depthThree = employee({
      id: "depth-3",
      fullName: "Depth Three",
      managerPositionId: "depth-2",
    });
    const depthTwo = employee({
      id: "depth-2",
      fullName: "Depth Two",
      managerPositionId: "depth-1",
      reports: [depthThree],
    });
    const depthOne = employee({
      id: "depth-1",
      fullName: "Depth One",
      managerPositionId: "root",
      reports: [depthTwo],
    });
    const root = employee({ id: "root", fullName: "Root", reports: [depthOne] });

    const graph = flattenOrgChart([root]);
    const collapsedById = Object.fromEntries(
      graph.nodes.map((node) => [node.id, node.style?.collapsed ?? false]),
    );

    expect(collapsedById).toEqual({
      [ORG_CHART_SYNTHETIC_ROOT_ID]: false,
      root: false,
      "depth-1": true,
      "depth-2": true,
      "depth-3": false,
    });
  });

  it("keeps an unloaded report count and collapses that manager", () => {
    const manager = employee({
      id: "manager",
      fullName: "Manager",
      managerPositionId: "root",
      reportCount: 2,
      reports: [],
    });
    const root = employee({ id: "root", fullName: "Root", reports: [manager] });

    const graph = flattenOrgChart([root]);
    const managerNode = graph.nodes.find((node) => node.id === "manager");

    expect(managerNode).toMatchObject({
      children: [],
      data: { kind: "employee", reportCount: 2 },
      style: { collapsed: true },
    });
  });

  it("keeps every reporting manager expanded when all levels are requested", () => {
    const leaf = employee({ id: "leaf", fullName: "Leaf" });
    const manager = employee({ id: "manager", fullName: "Manager", reports: [leaf] });
    const root = employee({ id: "root", fullName: "Root", reports: [manager] });

    const graph = flattenOrgChart([root], null, "all");

    expect(
      Object.fromEntries(graph.nodes.map((node) => [node.id, node.style?.collapsed ?? false])),
    ).toEqual({
      [ORG_CHART_SYNTHETIC_ROOT_ID]: false,
      root: false,
      manager: false,
      leaf: false,
    });
  });

  it("returns only the synthetic root for an empty forest", () => {
    const graph = flattenOrgChart([]);

    expect(graph.nodes).toHaveLength(1);
    expect(graph.nodes[0]?.id).toBe(ORG_CHART_SYNTHETIC_ROOT_ID);
    expect(graph.edges).toEqual([]);
  });

  it("expandsAncestorsAndFocusedUserWhileCollapsingReportingBranchesBelowFocus", () => {
    const chain = ["root", "ancestor", "focus", "direct-manager", "deeper-manager", "leaf"];
    const roots = chain.reduceRight<PositionTreeNode[]>(
      (reports, id) => [employee({ id, fullName: id, reports })],
      [],
    );

    const graph = flattenOrgChart(roots, "focus");

    expect(
      Object.fromEntries(graph.nodes.map((node) => [node.id, node.style?.collapsed ?? false])),
    ).toEqual({
      [ORG_CHART_SYNTHETIC_ROOT_ID]: false,
      root: false,
      ancestor: false,
      focus: false,
      "direct-manager": true,
      "deeper-manager": true,
      leaf: false,
    });
  });

  it("rejectsAMissingFocusedIdentifier", () => {
    const root = employee({ id: "root", fullName: "Root" });

    expect(() => flattenOrgChart([root], "missing")).toThrowError(
      "Org chart does not contain focused employee id: missing",
    );
    expect(() => flattenOrgChart([], "missing")).toThrowError();
    expect(() => flattenOrgChart([root], ORG_CHART_SYNTHETIC_ROOT_ID)).toThrowError();
  });

  it("rejectsADuplicateFocusedIdentifier", () => {
    const focus = employee({ id: "focus", fullName: "Focus" });
    const root = employee({ id: "root", fullName: "Root", reports: [focus] });

    expect(() => flattenOrgChart([root, focus], "focus")).toThrowError(
      "Org chart contains duplicate employee id: focus",
    );
  });

  it("rejects duplicate employee identifiers", () => {
    const root = employee({
      id: "duplicate",
      fullName: "Root",
      reports: [
        employee({
          id: "duplicate",
          fullName: "Report",
          managerPositionId: "duplicate",
        }),
      ],
    });

    expect(() => flattenOrgChart([root])).toThrowError(
      "Org chart contains duplicate employee id: duplicate",
    );
  });

  it("rejects an employee identifier that collides with the synthetic root", () => {
    const root = employee({
      id: ORG_CHART_SYNTHETIC_ROOT_ID,
      fullName: "Reserved",
    });

    expect(() => flattenOrgChart([root])).toThrowError(
      `Org chart employee id is reserved: ${ORG_CHART_SYNTHETIC_ROOT_ID}`,
    );
  });
});

describe("mergeDirectReports", () => {
  const shallowModel = () =>
    flattenOrgChart([
      employee({
        id: "root",
        fullName: "Root",
        reportCount: 1,
        reports: [
          employee({
            id: "manager",
            fullName: "Manager",
            managerPositionId: "root",
            reportCount: 2,
          }),
        ],
      }),
    ]);

  const directReports = [
    employee({
      id: "report-1",
      fullName: "Report One",
      managerPositionId: "manager",
      reportCount: 1,
    }),
    employee({ id: "report-2", fullName: "Report Two", managerPositionId: "manager" }),
  ];

  it("immutably inserts direct reports at the inherited depth with reporting edges", () => {
    const original = shallowModel();
    const merged = mergeDirectReports(original, "manager", directReports);

    expect(merged).not.toBe(original);
    expect(original.nodes.map((node) => node.id)).not.toContain("report-1");
    expect(merged.nodes.find((node) => node.id === "manager")).toMatchObject({
      children: ["report-1", "report-2"],
      data: { kind: "employee", reportCount: 2, depth: 1 },
    });
    expect(merged.nodes.find((node) => node.id === "report-1")).toMatchObject({
      children: [],
      data: { kind: "employee", reportCount: 1, depth: 2 },
      style: { collapsed: true },
    });
    expect(merged.edges.slice(-2)).toEqual([
      {
        id: "org-chart-edge:manager:report-1",
        source: "manager",
        target: "report-1",
        data: { synthetic: false },
      },
      {
        id: "org-chart-edge:manager:report-2",
        source: "manager",
        target: "report-2",
        data: { synthetic: false },
      },
    ]);
  });

  it("clears a stale positive count when the server returns no reports", () => {
    const merged = mergeDirectReports(shallowModel(), "manager", []);

    expect(merged.nodes.find((node) => node.id === "manager")).toMatchObject({
      children: [],
      data: { kind: "employee", reportCount: 0 },
      style: { collapsed: false },
    });
  });

  it("rejects invalid or repeated merges without changing the input", () => {
    const original = shallowModel();
    expect(() => mergeDirectReports(original, "missing", directReports)).toThrow("missing");
    expect(() =>
      mergeDirectReports(original, "manager", [
        { ...directReports[0]!, managerPositionId: "elsewhere" },
      ]),
    ).toThrow("managerPositionId");
    expect(() =>
      mergeDirectReports(original, "manager", [directReports[0]!, directReports[0]!]),
    ).toThrow("duplicate");
    expect(() =>
      mergeDirectReports(original, "manager", [{ ...directReports[0]!, id: "root" }]),
    ).toThrow("duplicate");

    const merged = mergeDirectReports(original, "manager", directReports);
    expect(() => mergeDirectReports(merged, "manager", directReports)).toThrow("already loaded");
    expect(original.nodes.map((node) => node.id)).not.toContain("report-1");
  });
});

const rootId = "10000000-0000-7000-8000-000000000001";
const reportId = "10000000-0000-7000-8000-000000000002";
const externalManagerId = "10000000-0000-7000-8000-000000000003";
const report: OrgChartResponse = {
  id: reportId,
  managerPositionId: rootId,
  occupancy: "OCCUPIED",
  occupant: {
    id: "20000000-0000-7000-8000-000000000002",
    fullName: "Margaret Hamilton",
    email: "margaret@example.com",
  },
  team: null,
  jobRole: { id: "30000000-0000-7000-8000-000000000001", name: "Engineer" },
  reportCount: 0,
  reports: [],
};
const root: OrgChartResponse = {
  ...report,
  id: rootId,
  managerPositionId: null,
  occupant: { ...report.occupant!, id: "20000000-0000-7000-8000-000000000001" },
  reportCount: 1,
  reports: [report],
};

function projectedPosition(position: OrgChartResponse): PositionTreeNode {
  if (position.occupancy === "VACANT") {
    return {
      ...position,
      occupancy: "VACANT",
      occupant: null,
      reports: position.reports.map(projectedPosition),
    };
  }
  return {
    ...position,
    occupancy: "OCCUPIED",
    occupant: {
      ...position.occupant!,
      email: position.occupant!.email ?? "",
      supplierName: position.occupant!.supplierName ?? null,
    },
    reports: position.reports.map(projectedPosition),
  };
}

describe("projectPositionForest", () => {
  it("normalizes an omitted supplier name while projecting parsed reporting trees", () => {
    const payload = [{ ...root, reports: [{ ...report, reportCount: 2 }] }];
    expect(projectPositionForest(zGetDefaultOrgChartResponse.parse(payload), null)).toEqual([
      {
        ...payload[0],
        occupant: { ...payload[0].occupant!, supplierName: null },
        reports: [
          {
            ...payload[0].reports[0],
            occupant: { ...payload[0].reports[0].occupant!, supplierName: null },
          },
        ],
      },
    ]);
    expect(projectPositionForest(zGetDefaultOrgChartResponse.parse([]), null)).toEqual([]);
    expectTypeOf<PositionOccupant["supplierName"]>().toEqualTypeOf<string | null>();
  });

  it("normalizes an omitted email so existing chart consumers keep a string", () => {
    const occupantWithoutEmail = Object.fromEntries(
      Object.entries(root.occupant!).filter(([key]) => key !== "email"),
    );
    const payload = [{ ...root, occupant: occupantWithoutEmail }];

    expect(projectPositionForest(zGetDefaultOrgChartResponse.parse(payload), null)).toMatchObject([
      { occupant: { email: "" } },
    ]);
  });

  it.each([
    ["duplicate root position IDs", [root, { ...root, occupant: null, occupancy: "VACANT" }]],
    [
      "duplicate position IDs across branches",
      [{ ...root, reportCount: 2, reports: [report, report] }],
    ],
    [
      "duplicate occupants across roots",
      [
        root,
        { ...report, id: externalManagerId, managerPositionId: null, occupant: root.occupant },
      ],
    ],
    [
      "duplicate occupants in descendants",
      [{ ...root, reports: [{ ...report, occupant: root.occupant }] }],
    ],
    ["occupied position without an occupant", [{ ...root, occupant: null }]],
    ["vacant position with an occupant", [{ ...root, occupancy: "VACANT" }]],
    ["root with a manager", [{ ...root, managerPositionId: externalManagerId }]],
    [
      "manager-parent mismatch",
      [{ ...root, reports: [{ ...report, managerPositionId: externalManagerId }] }],
    ],
    [
      "cycle returning to an ancestor position ID",
      [
        {
          ...root,
          reports: [
            {
              ...report,
              reportCount: 1,
              reports: [
                {
                  ...root,
                  managerPositionId: reportId,
                  occupancy: "VACANT",
                  occupant: null,
                  reportCount: 0,
                  reports: [],
                },
              ],
            },
          ],
        },
      ],
    ],
    ["report count below loaded descendants", [{ ...root, reportCount: 0 }]],
  ])("rejects %s after successful transport parsing", (_label, payload) => {
    const parsed = zGetDefaultOrgChartResponse.safeParse(payload);
    expect(parsed.success).toBe(true);
    expect(projectPositionForest(parsed.data!, null)).toBeNull();
  });

  it("allows a focused team root to retain its external manager", () => {
    const payload = [{ ...root, managerPositionId: externalManagerId }];
    expect(
      projectPositionForest(zGetFocusedTeamOrgChartResponse.parse(payload), undefined),
    ).toEqual(payload.map(projectedPosition));
  });

  it("still rejects broken descendants within a focused team forest", () => {
    const payload = [
      {
        ...root,
        managerPositionId: externalManagerId,
        reports: [{ ...report, managerPositionId: externalManagerId }],
      },
    ];
    const parsed = zGetFocusedTeamOrgChartResponse.safeParse(payload);
    expect(parsed.success).toBe(true);
    expect(projectPositionForest(parsed.data!, undefined)).toBeNull();
  });
});

describe("projectFocusedPosition", () => {
  it("projects a parsed focused root and its descendants", () => {
    expect(projectFocusedPosition(zGetFocusedPositionOrgChartResponse.parse(root))).toEqual(
      projectedPosition(root),
    );
  });

  it.each([
    ["wrong focused parent", { ...root, managerPositionId: externalManagerId }],
    [
      "broken nested parent",
      { ...root, reports: [{ ...report, managerPositionId: externalManagerId }] },
    ],
  ])("rejects %s after successful transport parsing", (_label, payload) => {
    const parsed = zGetFocusedPositionOrgChartResponse.safeParse(payload);
    expect(parsed.success).toBe(true);
    expect(projectFocusedPosition(parsed.data!)).toBeNull();
  });
});

describe("projectDirectReports", () => {
  it("projects shallow reports with unloaded descendants", () => {
    const payload = [{ ...report, reportCount: 2 }];
    expect(projectDirectReports(zListOrgChartReportsResponse.parse(payload), rootId)).toEqual(
      payload.map(projectedPosition),
    );
    expect(projectDirectReports(zListOrgChartReportsResponse.parse([]), rootId)).toEqual([]);
  });

  it.each([
    ["wrong manager", [{ ...report, managerPositionId: externalManagerId }]],
    ["duplicate positions", [report, report]],
    ["duplicate occupants", [report, { ...report, id: externalManagerId }]],
    [
      "embedded descendants",
      [
        {
          ...report,
          reportCount: 1,
          reports: [
            {
              ...root,
              id: externalManagerId,
              managerPositionId: reportId,
              reportCount: 0,
              reports: [],
            },
          ],
        },
      ],
    ],
  ])("rejects %s after successful transport parsing", (_label, payload) => {
    const parsed = zListOrgChartReportsResponse.safeParse(payload);
    expect(parsed.success).toBe(true);
    expect(projectDirectReports(parsed.data!, rootId)).toBeNull();
  });
});
