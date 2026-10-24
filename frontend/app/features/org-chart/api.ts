import type { ApiRequest } from "../../auth/session";
import type { UserTreeNode } from "./model";

export type LoadOrgChartResult =
  | { status: "success"; roots: UserTreeNode[] }
  | { status: "failure" };

const TEAM_COLOUR_PATTERN = /^#[0-9a-f]{6}$/;

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null;
}

function decodeTeam(value: unknown): UserTreeNode["team"] | undefined {
  if (value === null) {
    return null;
  }
  if (
    !isRecord(value)
    || typeof value.id !== "string"
    || typeof value.name !== "string"
    || typeof value.colour !== "string"
    || !TEAM_COLOUR_PATTERN.test(value.colour)
  ) {
    return undefined;
  }
  return { id: value.id, name: value.name, colour: value.colour };
}

function decodeJobRole(value: unknown): UserTreeNode["jobRole"] | undefined {
  if (value === null) {
    return null;
  }
  if (!isRecord(value) || typeof value.id !== "string" || typeof value.name !== "string") {
    return undefined;
  }
  return { id: value.id, name: value.name };
}

function decodeUserTreeNode(
  value: unknown,
  seenIds: Set<string>,
  expectedManagerId: string | null | undefined,
): UserTreeNode | null {
  if (!isRecord(value)) {
    return null;
  }
  const team = decodeTeam(value.team);
  const jobRole = decodeJobRole(value.jobRole);
  if (
    typeof value.id !== "string"
    || typeof value.fullName !== "string"
    || typeof value.email !== "string"
    || (value.supplierName !== null && typeof value.supplierName !== "string")
    || (value.managerId !== null && typeof value.managerId !== "string")
    || team === undefined
    || jobRole === undefined
    || !Array.isArray(value.roles)
    || value.roles.length === 0
    || !value.roles.every((role) => role === "USER" || role === "ADMIN")
    || !Number.isInteger(value.reportCount)
    || (value.reportCount as number) < 0
    || !Array.isArray(value.reports)
    || (expectedManagerId !== undefined && value.managerId !== expectedManagerId)
    || seenIds.has(value.id)
  ) {
    return null;
  }

  if ((value.reportCount as number) < value.reports.length) {
    return null;
  }
  seenIds.add(value.id);

  const reports: UserTreeNode[] = [];
  for (const reportValue of value.reports) {
    const report = decodeUserTreeNode(reportValue, seenIds, value.id);
    if (!report) {
      return null;
    }
    reports.push(report);
  }

  return {
    id: value.id,
    fullName: value.fullName,
    email: value.email,
    supplierName: value.supplierName,
    managerId: value.managerId,
    team,
    jobRole,
    roles: value.roles,
    reportCount: value.reportCount as number,
    reports,
  };
}

export function decodeUserTree(value: unknown): UserTreeNode[] | null {
  if (!Array.isArray(value)) {
    return null;
  }
  const seenIds = new Set<string>();
  const roots: UserTreeNode[] = [];
  for (const rootValue of value) {
    const root = decodeUserTreeNode(rootValue, seenIds, null);
    if (!root) {
      return null;
    }
    roots.push(root);
  }
  return roots;
}

export function decodeFocusedUserTree(value: unknown): UserTreeNode | null {
  return decodeUserTreeNode(value, new Set<string>(), null);
}

export function decodeFocusedTeamForest(value: unknown): UserTreeNode[] | null {
  if (!Array.isArray(value)) {
    return null;
  }
  const seenIds = new Set<string>();
  const roots: UserTreeNode[] = [];
  for (const rootValue of value) {
    const root = decodeUserTreeNode(rootValue, seenIds, undefined);
    if (!root) {
      return null;
    }
    roots.push(root);
  }
  return roots;
}

export function decodeReportsByManagerId(value: unknown, managerId: string): UserTreeNode[] | null {
  if (!Array.isArray(value)) {
    return null;
  }
  const seenIds = new Set<string>();
  const reports: UserTreeNode[] = [];
  for (const reportValue of value) {
    const report = decodeUserTreeNode(reportValue, seenIds, managerId);
    if (!report || report.reports.length > 0) {
      return null;
    }
    reports.push(report);
  }
  return reports;
}

export async function loadOrgChart(request: ApiRequest): Promise<LoadOrgChartResult> {
  try {
    const result = await request("/api/org-chart/default", { method: "GET" });
    if (result.kind !== "success" || !result.response.ok) {
      return { status: "failure" };
    }
    const roots = decodeUserTree(await result.response.json());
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
    const roots = decodeUserTree(await result.response.json());
    return roots ? { status: "success", roots } : { status: "failure" };
  } catch {
    return { status: "failure" };
  }
}

export async function loadReportsByManagerId(
  request: ApiRequest,
  managerId: string,
  signal?: AbortSignal,
): Promise<LoadOrgChartResult> {
  try {
    const init: RequestInit = signal ? { method: "GET", signal } : { method: "GET" };
    const result = await request(
      `/api/org-chart/managers/${encodeURIComponent(managerId)}/reports`,
      init,
    );
    if (result.kind !== "success" || !result.response.ok) {
      return { status: "failure" };
    }
    const roots = decodeReportsByManagerId(await result.response.json(), managerId);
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
    const root = decodeFocusedUserTree(await result.response.json());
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
