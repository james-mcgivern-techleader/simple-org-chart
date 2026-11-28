import {
  zGetDefaultOrgChartResponse,
  zGetFocusedPositionOrgChartResponse,
  zGetFocusedTeamOrgChartResponse,
  zGetFocusedUserOrgChartResponse,
  zGetFullOrgChartResponse,
  zListOrgChartReportsResponse,
} from "../../api/generated/zod.gen";
import { parseApiResponse } from "../../api/parse-response";
import type { ApiRequest } from "../../auth/session";
import {
  projectDirectReports,
  projectFocusedPosition,
  projectPositionForest,
  type PositionTreeNode,
} from "./model";

export type LoadOrgChartResult =
  { status: "success"; roots: PositionTreeNode[] } | { status: "failure" };

export async function loadOrgChart(request: ApiRequest): Promise<LoadOrgChartResult> {
  try {
    const result = await request("/api/org-chart/default", { method: "GET" });
    if (result.kind !== "success" || !result.response.ok) {
      return { status: "failure" };
    }
    const parsed = parseApiResponse(zGetDefaultOrgChartResponse, await result.response.json());
    const roots = parsed && projectPositionForest(parsed, null);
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
    const parsed = parseApiResponse(zGetFullOrgChartResponse, await result.response.json());
    const roots = parsed && projectPositionForest(parsed, null);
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
    const parsed = parseApiResponse(zListOrgChartReportsResponse, await result.response.json());
    const roots = parsed && projectDirectReports(parsed, managerId);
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
    const result = await request(`/api/org-chart/focused-user/${encodeURIComponent(userId)}`, {
      method: "GET",
    });
    if (result.kind !== "success" || !result.response.ok) {
      return { status: "failure" };
    }
    const parsed = parseApiResponse(zGetFocusedUserOrgChartResponse, await result.response.json());
    const root = parsed && projectFocusedPosition(parsed);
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
    const result = await request(`/api/org-chart/focused-team/${encodeURIComponent(teamId)}`, {
      method: "GET",
    });
    if (result.kind !== "success" || !result.response.ok) {
      return { status: "failure" };
    }
    const parsed = parseApiResponse(zGetFocusedTeamOrgChartResponse, await result.response.json());
    const roots = parsed && projectPositionForest(parsed, undefined);
    return roots ? { status: "success", roots } : { status: "failure" };
  } catch {
    return { status: "failure" };
  }
}

export async function loadFocusedPositionOrgChart(
  request: ApiRequest,
  positionId: string,
): Promise<LoadOrgChartResult> {
  try {
    const result = await request(
      `/api/org-chart/focused-position/${encodeURIComponent(positionId)}`,
      { method: "GET" },
    );
    if (result.kind !== "success" || !result.response.ok) return { status: "failure" };
    const parsed = parseApiResponse(
      zGetFocusedPositionOrgChartResponse,
      await result.response.json(),
    );
    const root = parsed && projectFocusedPosition(parsed);
    return root ? { status: "success", roots: [root] } : { status: "failure" };
  } catch {
    return { status: "failure" };
  }
}
