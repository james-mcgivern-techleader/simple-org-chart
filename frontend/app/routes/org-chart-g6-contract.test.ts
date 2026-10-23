import { Graph } from "@antv/g6";
import hierarchy from "@antv/hierarchy";
import { describe, expect, it } from "vitest";

import {
  ORG_CHART_SYNTHETIC_ROOT_ID,
  flattenOrgChart,
  type UserTreeNode,
} from "./org-chart-model";

describe("G6 org-chart data contract", () => {
  it("establishes the tree relationships used by collapse and expand", () => {
    const nestedReport: UserTreeNode = {
      id: "nested-report",
      fullName: "Nested Report",
      email: "nested@example.com",
      managerId: "report",
      team: null,
      jobRole: null,
      roles: ["USER"],
      reports: [],
    };
    const report: UserTreeNode = {
      id: "report",
      fullName: "Report",
      email: "report@example.com",
      managerId: "manager",
      team: null,
      jobRole: null,
      roles: ["USER"],
      reports: [nestedReport],
    };
    const manager: UserTreeNode = {
      id: "manager",
      fullName: "Manager",
      email: "manager@example.com",
      managerId: null,
      team: null,
      jobRole: null,
      roles: ["USER"],
      reports: [report],
    };
    const graph = new Graph({
      container: document.createElement("div"),
      data: flattenOrgChart([manager]),
      animation: false,
    });

    expect(graph.getChildrenData(ORG_CHART_SYNTHETIC_ROOT_ID).map(({ id }) => id)).toEqual([
      "manager",
    ]);
    expect(graph.getChildrenData("manager").map(({ id }) => id)).toEqual(["report"]);
    expect(graph.getChildrenData("report").map(({ id }) => id)).toEqual(["nested-report"]);

    graph.destroy();
  });

  it("keeps card bounds apart with the configured compact-box callbacks", () => {
    const tree = hierarchy.compactBox({
      id: ORG_CHART_SYNTHETIC_ROOT_ID,
      children: [{
        id: "manager",
        children: [{ id: "left" }, { id: "right" }],
      }],
    }, {
      direction: "TB",
      getWidth: ({ id }) => id === ORG_CHART_SYNTHETIC_ROOT_ID ? 1 : 260,
      getHeight: ({ id }) => id === ORG_CHART_SYNTHETIC_ROOT_ID ? 1 : 124,
      getHGap: ({ id }) => id === ORG_CHART_SYNTHETIC_ROOT_ID ? 0 : 50,
      getVGap: ({ id }) => id === ORG_CHART_SYNTHETIC_ROOT_ID ? 0 : 70,
    });
    const positioned = new Map<string, { x: number; y: number }>();
    tree.eachNode((node) => positioned.set(String(node.id), { x: node.x, y: node.y }));

    const left = positioned.get("left")!;
    const right = positioned.get("right")!;
    const manager = positioned.get("manager")!;
    expect(Math.abs(right.x - left.x)).toBeGreaterThanOrEqual(260 + 50);
    expect(Math.abs(left.y - manager.y)).toBeGreaterThanOrEqual(124 + 70);
  });
});
