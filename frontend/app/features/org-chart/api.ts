import type { ApiRequest } from "../../auth/session";
import type { PositionTreeNode, PositionOccupant } from "./model";

export type LoadOrgChartResult =
  | { status: "success"; roots: PositionTreeNode[] }
  | { status: "failure" };

const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/;
function isUuid(value: unknown): value is string {
  return typeof value === "string" && UUID.test(value);
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

function exactKeys(value: Record<string, unknown>, keys: string[]): boolean {
  return Object.keys(value).length === keys.length && keys.every((key) => Object.hasOwn(value, key));
}

function decodeTeam(value: unknown): PositionTreeNode["team"] | undefined {
  if (value === null) return null;
  if (!isRecord(value) || !exactKeys(value, ["id", "name", "colour"]) || !isUuid(value.id)
    || typeof value.name !== "string" || typeof value.colour !== "string" || !/^#[0-9a-f]{6}$/.test(value.colour)) return undefined;
  return { id: value.id, name: value.name, colour: value.colour };
}

function decodeJobRole(value: unknown): PositionTreeNode["jobRole"] | null {
  if (!isRecord(value) || !exactKeys(value, ["id", "name"]) || !isUuid(value.id) || typeof value.name !== "string" || !value.name.trim()) return null;
  return { id: value.id, name: value.name };
}

function decodeOccupant(value: unknown): PositionOccupant | null {
  if (!isRecord(value) || !exactKeys(value, ["id", "fullName", "email", "supplierName", "roles"])
    || !isUuid(value.id) || typeof value.fullName !== "string" || typeof value.email !== "string"
    || (value.supplierName !== null && typeof value.supplierName !== "string")
    || !Array.isArray(value.roles) || value.roles.length === 0
    || !value.roles.every((role) => role === "USER" || role === "ADMIN")
    || new Set(value.roles).size !== value.roles.length) return null;
  return { id: value.id, fullName: value.fullName, email: value.email, supplierName: value.supplierName, roles: value.roles };
}

function decodePositionTreeNode(
  value: unknown, seenIds: Set<string>, occupantIds: Set<string>, expectedManagerId: string | null | undefined,
): PositionTreeNode | null {
  if (!isRecord(value) || !exactKeys(value, ["id", "managerPositionId", "occupancy", "occupant", "team", "jobRole", "reportCount", "reports"])) return null;
  const team = decodeTeam(value.team);
  const jobRole = decodeJobRole(value.jobRole);
  if (!isUuid(value.id) || (value.managerPositionId !== null && !isUuid(value.managerPositionId))
    || team === undefined || jobRole === null || !Number.isSafeInteger(value.reportCount)
    || (value.reportCount as number) < 0 || !Array.isArray(value.reports)
    || (value.reportCount as number) < value.reports.length
    || (expectedManagerId !== undefined && value.managerPositionId !== expectedManagerId)
    || seenIds.has(value.id)) return null;
  const occupant = value.occupancy === "OCCUPIED" ? decodeOccupant(value.occupant) : null;
  if (value.occupancy === "OCCUPIED" ? occupant === null
    : value.occupancy !== "VACANT" || value.occupant !== null) return null;
  if (occupant && occupantIds.has(occupant.id)) return null;
  seenIds.add(value.id);
  if (occupant) occupantIds.add(occupant.id);
  const reports: PositionTreeNode[] = [];
  for (const child of value.reports) {
    const report = decodePositionTreeNode(child, seenIds, occupantIds, value.id);
    if (!report) return null;
    reports.push(report);
  }
  const base = { id: value.id, managerPositionId: value.managerPositionId, team, jobRole, reportCount: value.reportCount as number, reports };
  return occupant ? { ...base, occupancy: "OCCUPIED", occupant } : { ...base, occupancy: "VACANT", occupant: null };
}

function decodeForest(value: unknown, managerId: string | null | undefined): PositionTreeNode[] | null {
  if (!Array.isArray(value)) return null;
  const ids = new Set<string>();
  const occupants = new Set<string>();
  const roots: PositionTreeNode[] = [];
  for (const item of value) {
    const root = decodePositionTreeNode(item, ids, occupants, managerId);
    if (!root) return null;
    roots.push(root);
  }
  return roots;
}

export function decodePositionTree(value: unknown): PositionTreeNode[] | null {
  return decodeForest(value, null);
}

export function decodeFocusedPositionTree(value: unknown): PositionTreeNode | null {
  return decodePositionTreeNode(value, new Set(), new Set(), null);
}

export function decodeFocusedTeamForest(value: unknown): PositionTreeNode[] | null {
  return decodeForest(value, undefined);
}

export function decodeReportsByPositionId(value: unknown, positionId: string): PositionTreeNode[] | null {
  const reports = decodeForest(value, positionId);
  return reports?.every((report) => report.reports.length === 0) ? reports : null;
}

export async function loadOrgChart(request: ApiRequest): Promise<LoadOrgChartResult> {
  try {
    const result = await request("/api/org-chart/default", { method: "GET" });
    if (result.kind !== "success" || !result.response.ok) {
      return { status: "failure" };
    }
    const roots = decodePositionTree(await result.response.json());
    return roots ? { status: "success", roots } : { status: "failure" };
  } catch {
    return { status: "failure" };
  }
}

export async function loadFullOrgChart(request: ApiRequest): Promise<LoadOrgChartResult> {
  try {
    const result = await request("/api/org-chart", { method: "GET" });
    if (result.kind !== "success" || !result.response.ok) {
      return { status: "failure" };
    }
    const roots = decodePositionTree(await result.response.json());
    return roots ? { status: "success", roots } : { status: "failure" };
  } catch {
    return { status: "failure" };
  }
}

export async function loadReportsByPositionId(
  request: ApiRequest,
  managerId: string,
  signal?: AbortSignal,
): Promise<LoadOrgChartResult> {
  try {
    const init: RequestInit = signal ? { method: "GET", signal } : { method: "GET" };
    const result = await request(
      `/api/org-chart/positions/${encodeURIComponent(managerId)}/reports`,
      init,
    );
    if (result.kind !== "success" || !result.response.ok) {
      return { status: "failure" };
    }
    const roots = decodeReportsByPositionId(await result.response.json(), managerId);
    return roots ? { status: "success", roots } : { status: "failure" };
  } catch {
    return { status: "failure" };
  }
}

export async function loadFocusedUserOrgChart(
  request: ApiRequest,
  userId: string,
): Promise<LoadOrgChartResult> {
  try {
    const result = await request(`/api/org-chart/focused-user/${encodeURIComponent(userId)}`, { method: "GET" });
    if (result.kind !== "success" || !result.response.ok) {
      return { status: "failure" };
    }
    const root = decodeFocusedPositionTree(await result.response.json());
    return root ? { status: "success", roots: [root] } : { status: "failure" };
  } catch {
    return { status: "failure" };
  }
}

export async function loadFocusedTeamOrgChart(
  request: ApiRequest,
  teamId: string,
): Promise<LoadOrgChartResult> {
  try {
    const result = await request(`/api/org-chart/focused-team/${encodeURIComponent(teamId)}`, { method: "GET" });
    if (result.kind !== "success" || !result.response.ok) {
      return { status: "failure" };
    }
    const roots = decodeFocusedTeamForest(await result.response.json());
    return roots ? { status: "success", roots } : { status: "failure" };
  } catch {
    return { status: "failure" };
  }
}

export async function loadFocusedPositionOrgChart(request: ApiRequest, positionId: string): Promise<LoadOrgChartResult> {
  try {
    const result = await request(`/api/org-chart/focused-position/${encodeURIComponent(positionId)}`, { method: "GET" });
    if (result.kind !== "success" || !result.response.ok) return { status: "failure" };
    const root = decodeFocusedPositionTree(await result.response.json());
    return root ? { status: "success", roots: [root] } : { status: "failure" };
  } catch {
    return { status: "failure" };
  }
}
