import { Graph } from "@antv/g6";
import hierarchy from "@antv/hierarchy";
import { describe, expect, it } from "vitest";

import {
  ORG_CHART_SYNTHETIC_ROOT_ID,
  ORG_CHART_NODE_HEIGHT,
  flattenOrgChart,
  type PositionTreeNode,
} from "./model";

describe("G6 org-chart data contract", () => {
  it.each([
    { focusedUserId: null, reportCollapsed: true },
    { focusedUserId: "report", reportCollapsed: false },
  ])(
    "establishes tree relationships and collapse data with focus $focusedUserId",
    ({ focusedUserId, reportCollapsed }) => {
      const nestedReport: PositionTreeNode = {
        id: "nested-report",
        occupancy: "OCCUPIED",
        occupant: {
          id: "nested-report",
          fullName: "Nested Report",
          email: "nested@example.com",
          supplierName: null,
          roles: ["USER"],
        },
        managerPositionId: "report",
        team: null,
        jobRole: { id: "20000000-0000-0000-0000-000000000001", name: "Engineer" },
        reportCount: 0,
        reports: [],
      };
      const report: PositionTreeNode = {
        id: "report",
        occupancy: "OCCUPIED",
        occupant: {
          id: "report",
          fullName: "Report",
          email: "report@example.com",
          supplierName: null,
          roles: ["USER"],
        },
        managerPositionId: "manager",
        team: null,
        jobRole: { id: "20000000-0000-0000-0000-000000000001", name: "Engineer" },
        reportCount: 1,
        reports: [nestedReport],
      };
      const manager: PositionTreeNode = {
        id: "manager",
        occupancy: "OCCUPIED",
        occupant: {
          id: "manager",
          fullName: "Manager",
          email: "manager@example.com",
          supplierName: "External Partners Ltd",
          roles: ["USER"],
        },
        managerPositionId: null,
        team: null,
        jobRole: { id: "20000000-0000-0000-0000-000000000001", name: "Engineer" },
        reportCount: 1,
        reports: [report],
      };
      const graph = new Graph({
        container: document.createElement("div"),
        data: flattenOrgChart([manager], focusedUserId),
        animation: false,
      });

      expect(graph.getChildrenData(ORG_CHART_SYNTHETIC_ROOT_ID).map(({ id }) => id)).toEqual([
        "manager",
      ]);
      expect(graph.getChildrenData("manager").map(({ id }) => id)).toEqual(["report"]);
      expect(graph.getChildrenData("report").map(({ id }) => id)).toEqual(["nested-report"]);
      expect(graph.getNodeData("manager").style?.collapsed).toBe(false);
      expect(graph.getNodeData("report").style?.collapsed).toBe(reportCollapsed);
      expect(graph.getNodeData("nested-report").style?.collapsed).toBe(false);

      graph.destroy();
    },
  );

  it("keeps card bounds apart with the configured compact-box callbacks", () => {
    const tree = hierarchy.compactBox(
      {
        id: ORG_CHART_SYNTHETIC_ROOT_ID,
        children: [
          {
            id: "manager",
            children: [{ id: "left" }, { id: "right" }],
          },
        ],
      },
      {
        direction: "TB",
        getWidth: ({ id }) => (id === ORG_CHART_SYNTHETIC_ROOT_ID ? 1 : 260),
        getHeight: ({ id }) => (id === ORG_CHART_SYNTHETIC_ROOT_ID ? 1 : ORG_CHART_NODE_HEIGHT),
        getHGap: ({ id }) => (id === ORG_CHART_SYNTHETIC_ROOT_ID ? 0 : 50),
        getVGap: ({ id }) => (id === ORG_CHART_SYNTHETIC_ROOT_ID ? 0 : 70),
      },
    );
    const positioned = new Map<string, { x: number; y: number }>();
    tree.eachNode((node) => positioned.set(String(node.id), { x: node.x, y: node.y }));

    const left = positioned.get("left")!;
    const right = positioned.get("right")!;
    const manager = positioned.get("manager")!;
    expect(Math.abs(right.x - left.x)).toBeGreaterThanOrEqual(260 + 50);
    expect(Math.abs(left.y - manager.y)).toBeGreaterThanOrEqual(ORG_CHART_NODE_HEIGHT + 70);
  });
});
