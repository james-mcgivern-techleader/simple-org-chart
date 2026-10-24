import { useEffect, useState } from "react";

import type { ApiRequest } from "../../auth/session";
import { useSession } from "../../auth/session-context";
import {
  loadFocusedTeamOrgChart,
  loadFocusedUserOrgChart,
  loadFullOrgChart,
  loadOrgChart,
} from "./api";
import type { OrgChartFocus, UserTreeNode } from "./model";

export type OrgChartLoadState =
  | { status: "idle" }
  | { status: "loading" }
  | { status: "loaded"; roots: UserTreeNode[] }
  | { status: "error" };

export function useOrgChart(
  focus: OrgChartFocus = null,
  reloadGeneration = 0,
  enabled = true,
  fullOrg = false,
): OrgChartLoadState {
  const { request } = useSession();
  const focusKind = focus?.kind ?? null;
  const focusId = focus?.id ?? null;
  const [requestState, setRequestState] = useState<{
    enabled: boolean;
    focusKind: "user" | "team" | null;
    focusId: string | null;
    reloadGeneration: number;
    fullOrg: boolean;
    state: OrgChartLoadState;
  }>({
    enabled,
    focusKind,
    focusId,
    reloadGeneration,
    fullOrg,
    state: enabled ? { status: "loading" } : { status: "idle" },
  });
  const isCurrentRequest = requestState.enabled === enabled
    && requestState.focusKind === focusKind
    && requestState.focusId === focusId
    && requestState.reloadGeneration === reloadGeneration
    && requestState.fullOrg === fullOrg;
  const state = isCurrentRequest
    ? requestState.state
    : (enabled ? ({ status: "loading" } as const) : ({ status: "idle" } as const));
  if (!isCurrentRequest) {
    // Forget the old view immediately, including when navigation returns to
    // its ID before the intervening request has completed.
    setRequestState({
      enabled,
      focusKind,
      focusId,
      reloadGeneration,
      fullOrg,
      state: enabled ? { status: "loading" } : { status: "idle" },
    });
  }

  useEffect(() => {
    if (!enabled) {
      return;
    }
    const controller = new AbortController();
    const abortableRequest: ApiRequest = (input, init = {}) => request(input, {
      ...init,
      signal: controller.signal,
    });
    const load = fullOrg
      ? loadFullOrgChart(abortableRequest)
      : focusKind === null
        ? loadOrgChart(abortableRequest)
      : focusKind === "user"
        ? loadFocusedUserOrgChart(abortableRequest, focusId ?? "")
        : loadFocusedTeamOrgChart(abortableRequest, focusId ?? "");

    void load.then((result) => {
      if (controller.signal.aborted) {
        return;
      }
      setRequestState({
        enabled,
        focusKind,
        focusId,
        reloadGeneration,
        fullOrg,
        state: result.status === "success"
          ? { status: "loaded", roots: result.roots }
          : { status: "error" },
      });
    });

    return () => {
      controller.abort();
    };
  }, [enabled, focusId, focusKind, fullOrg, reloadGeneration, request]);

  return state;
}
