import type { LocalRole } from "../../auth/session";

export type UserTreeNode = {
  id: string;
  fullName: string;
  email: string;
  supplierName: string | null;
  managerId: string | null;
  team: { id: string; name: string; colour: string } | null;
  jobRole: { id: string; name: string } | null;
  roles: LocalRole[];
  reportCount: number;
  reports: UserTreeNode[];
};

export type OrgChartFocus =
  | { kind: "user"; id: string }
  | { kind: "team"; id: string }
  | null;

export type OrgChartInitialExpansion = "progressive" | "all";

export const ORG_CHART_SYNTHETIC_ROOT_ID = "__simple_org_chart_forest_root__";
export const ORG_CHART_NODE_WIDTH = 260;
export const ORG_CHART_NODE_HEIGHT = 172;
export const ORG_CHART_NODE_GAP = 50;
export const ORG_CHART_RANK_GAP = 70;
export const ORG_CHART_DETAIL_ZOOM = 0.75;
export const ORG_CHART_ZOOM_RANGE: [number, number] = [0.25, 1.5];
export const ORG_CHART_FIT_PADDING = 48;
export const ORG_CHART_MAX_INITIAL_ZOOM = 1;
export const ORG_CHART_TEXT_MAX_LENGTH = 34;

const DEFAULT_CARD_COLOUR = "#ffffff";
const DARK_CARD_TEXT = "#000000";
const LIGHT_CARD_TEXT = "#ffffff";

export type OrgChartSyntheticNodeData = {
  kind: "synthetic";
};

export type OrgChartEmployeeNodeData = {
  kind: "employee";
  fullName: string;
  email: string;
  supplierName: string | null;
  jobRoleName: string | null;
  cardColour: string;
  textColour: string;
  reportCount: number;
  depth: number;
};

export type OrgChartNodeData = OrgChartSyntheticNodeData | OrgChartEmployeeNodeData;

export type OrgChartGraphNode = {
  id: string;
  children: string[];
  data: OrgChartNodeData;
  style?: {
    collapsed?: boolean;
    opacity?: number;
    size?: [number, number];
  };
};

export type OrgChartGraphEdge = {
  id: string;
  source: string;
  target: string;
  data: { synthetic: boolean };
  style?: { opacity: number };
};

export type OrgChartGraphModel = {
  nodes: OrgChartGraphNode[];
  edges: OrgChartGraphEdge[];
};

function employeeGraphNode(
  user: UserTreeNode,
  depth: number,
  collapsed: boolean,
): OrgChartGraphNode {
  const cardColour = user.team?.colour ?? DEFAULT_CARD_COLOUR;
  return {
    id: user.id,
    children: user.reports.map((report) => report.id),
    data: {
      kind: "employee",
      fullName: user.fullName,
      email: user.email,
      supplierName: user.supplierName,
      jobRoleName: user.jobRole?.name ?? null,
      cardColour,
      textColour: readableCardTextColour(cardColour),
      reportCount: user.reportCount,
      depth,
    },
    style: { collapsed },
  };
}

export function readableCardTextColour(backgroundColour: string): string {
  const channels = [1, 3, 5].map(
    (offset) => Number.parseInt(backgroundColour.slice(offset, offset + 2), 16) / 255,
  );
  const [red, green, blue] = channels.map((channel) => (
    channel <= 0.04045 ? channel / 12.92 : ((channel + 0.055) / 1.055) ** 2.4
  ));
  const luminance = 0.2126 * red + 0.7152 * green + 0.0722 * blue;
  return luminance > 0.179 ? DARK_CARD_TEXT : LIGHT_CARD_TEXT;
}

export function flattenOrgChart(
  roots: UserTreeNode[],
  focusedUserId?: string | null,
  initialExpansion: OrgChartInitialExpansion = "progressive",
): OrgChartGraphModel {
  const nodes: OrgChartGraphNode[] = [{
    id: ORG_CHART_SYNTHETIC_ROOT_ID,
    children: roots.map((root) => root.id),
    data: { kind: "synthetic" },
    style: { opacity: 0, size: [1, 1] },
  }];
  const edges: OrgChartGraphEdge[] = [];
  const employeeIds = new Set<string>();

  const visit = (user: UserTreeNode, depth: number, parentId: string | null): void => {
    if (user.id === ORG_CHART_SYNTHETIC_ROOT_ID) {
      throw new Error(`Org chart employee id is reserved: ${user.id}`);
    }
    if (employeeIds.has(user.id)) {
      throw new Error(`Org chart contains duplicate employee id: ${user.id}`);
    }
    employeeIds.add(user.id);

    nodes.push(employeeGraphNode(
      user,
      depth,
      initialExpansion === "progressive" && depth >= 1 && user.reportCount > 0,
    ));

    if (parentId === null) {
      edges.push({
        id: `org-chart-edge:synthetic:${user.id}`,
        source: ORG_CHART_SYNTHETIC_ROOT_ID,
        target: user.id,
        data: { synthetic: true },
        style: { opacity: 0 },
      });
    } else {
      edges.push({
        id: `org-chart-edge:${parentId}:${user.id}`,
        source: parentId,
        target: user.id,
        data: { synthetic: false },
      });
    }

    for (const report of user.reports) {
      visit(report, depth + 1, user.id);
    }
  };

  for (const root of roots) {
    visit(root, 0, null);
  }

  if (focusedUserId != null) {
    const focus = nodes.find((node) => node.id === focusedUserId);
    if (!focus || focus.data.kind !== "employee") {
      throw new Error(`Org chart does not contain focused employee id: ${focusedUserId}`);
    }
    const focusDepth = focus.data.depth;
    for (const node of nodes) {
      if (node.data.kind === "employee") {
        node.style = {
          ...node.style,
          collapsed: node.data.depth > focusDepth && node.data.reportCount > 0,
        };
      }
    }
  }

  return { nodes, edges };
}

export function mergeDirectReports(
  model: OrgChartGraphModel,
  managerId: string,
  reports: UserTreeNode[],
): OrgChartGraphModel {
  const manager = model.nodes.find((node) => node.id === managerId);
  if (!manager || manager.data.kind !== "employee") {
    throw new Error(`Org chart manager is missing: ${managerId}`);
  }
  if (manager.children.length > 0) {
    throw new Error(`Org chart manager reports are already loaded: ${managerId}`);
  }

  const existingIds = new Set(model.nodes.map((node) => node.id));
  const reportIds = new Set<string>();
  for (const report of reports) {
    if (report.managerId !== managerId) {
      throw new Error(`Org chart report has mismatched managerId: ${report.id}`);
    }
    if (report.reports.length > 0) {
      throw new Error(`Org chart direct report contains embedded reports: ${report.id}`);
    }
    if (existingIds.has(report.id) || reportIds.has(report.id)) {
      throw new Error(`Org chart contains duplicate employee id: ${report.id}`);
    }
    reportIds.add(report.id);
  }

  const childIds = reports.map((report) => report.id);
  const nodes = model.nodes.map((node) => node.id === managerId
    ? {
        ...node,
        children: childIds,
        data: { ...manager.data, reportCount: reports.length },
        style: { ...node.style, collapsed: reports.length > 0 && node.style?.collapsed === true },
      }
    : node);
  const depth = manager.data.depth + 1;
  nodes.push(...reports.map((report) => employeeGraphNode(report, depth, report.reportCount > 0)));

  return {
    nodes,
    edges: [
      ...model.edges,
      ...reports.map((report): OrgChartGraphEdge => ({
        id: `org-chart-edge:${managerId}:${report.id}`,
        source: managerId,
        target: report.id,
        data: { synthetic: false },
      })),
    ],
  };
}
