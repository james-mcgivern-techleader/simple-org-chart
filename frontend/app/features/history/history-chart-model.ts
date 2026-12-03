import type { HistoricalChartNode, HistoricalOrgChart } from "../../api/generated/types.gen";
import type { PositionTreeNode } from "../org-chart/model";

function uniqueIndex<T extends { id: string }>(items: T[]): Map<string, T> {
  const index = new Map(items.map((item) => [item.id, item]));
  if (index.size !== items.length) throw new Error("Duplicate historical identity");
  return index;
}
function indexChart(chart: HistoricalOrgChart) {
  return {
    people: uniqueIndex(chart.people),
    teams: uniqueIndex(chart.teams),
    roles: uniqueIndex(chart.jobRoles),
    positions: uniqueIndex(chart.nodes),
  };
}
function projectPosition(
  position: HistoricalChartNode,
  { people, teams, roles }: ReturnType<typeof indexChart>,
): PositionTreeNode {
  const occupant = position.occupantId === null ? null : people.get(position.occupantId);
  const jobRole = roles.get(position.jobRoleId);
  const team = position.teamId === null ? null : teams.get(position.teamId);
  if (!jobRole || occupant === undefined || team === undefined)
    throw new Error("Incomplete historical chart");
  if (
    (position.occupancy === "OCCUPIED") !== (occupant !== null) ||
    (occupant && occupant.positionId !== position.id)
  )
    throw new Error("Invalid historical occupant");
  const base = {
    id: position.id,
    managerPositionId: position.managerPositionId,
    jobRole,
    team,
    reportCount: 0,
    reports: [],
  };
  return occupant
    ? { ...base, occupancy: "OCCUPIED", occupant }
    : { ...base, occupancy: "VACANT", occupant: null };
}
export function projectHistoricalChart(chart: HistoricalOrgChart): PositionTreeNode[] {
  const index = indexChart(chart);
  const { people, positions } = index;
  const nodes = new Map<string, PositionTreeNode>();
  for (const position of [...chart.nodes].sort((a, b) => a.id.localeCompare(b.id))) {
    nodes.set(position.id, projectPosition(position, index));
  }
  for (const person of people.values()) {
    if (person.positionId !== null && positions.get(person.positionId)?.occupantId !== person.id)
      throw new Error("Invalid historical position");
  }
  for (const node of nodes.values()) {
    if (node.managerPositionId !== null) {
      const parent = nodes.get(node.managerPositionId);
      if (!parent) throw new Error("Incomplete historical chart");
      parent.reports.push(node);
      parent.reportCount++;
    }
  }
  const roots = [...chart.rootIds].sort().map((id) => nodes.get(id)!);
  if (roots.some((root) => !root || root.managerPositionId !== null))
    throw new Error("Invalid historical root");
  const visited = new Set<string>(),
    pending = [...roots];
  while (pending.length) {
    const node = pending.pop();
    if (!node || visited.has(node.id)) throw new Error("Invalid historical chart");
    visited.add(node.id);
    pending.push(...node.reports);
  }
  if (visited.size !== nodes.size) throw new Error("Incomplete historical chart");
  return roots;
}
export function historicalPositionDetails(chart: HistoricalOrgChart) {
  const { people, teams, roles, positions } = indexChart(chart);
  return [...chart.nodes]
    .sort((a, b) => a.id.localeCompare(b.id))
    .map((node) => {
      const managerName = historicalManagerName(
        positions.get(node.managerPositionId ?? ""),
        people,
      );
      const description = `Manager: ${managerName} · Team: ${teams.get(node.teamId ?? "")?.name ?? "None"} · Role: ${roles.get(node.jobRoleId)?.name ?? node.name} · Occupant: ${people.get(node.occupantId ?? "")?.fullName ?? "Vacant"}`;
      return { node, description };
    });
}
function historicalManagerName(
  manager: HistoricalChartNode | undefined,
  people: ReturnType<typeof indexChart>["people"],
) {
  return people.get(manager?.occupantId ?? "")?.fullName ?? manager?.name ?? "None";
}
