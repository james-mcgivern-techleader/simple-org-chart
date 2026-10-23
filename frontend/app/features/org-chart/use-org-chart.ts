import { useEffect, useState } from "react";

import type { ApiRequest } from "../../auth/session";
import { useSession } from "../../auth/session-context";
import { loadFocusedOrgChart, loadOrgChart } from "./api";
import type { UserTreeNode } from "./model";

export type OrgChartLoadState =
  | { status: "loading" }
  | { status: "loaded"; roots: UserTreeNode[] }
  | { status: "error" };

export function useOrgChart(focusedUserId: string | null = null, reloadGeneration = 0): OrgChartLoadState {
  const { request } = useSession();
  const [requestState, setRequestState] = useState<{
    focusedUserId: string | null;
    reloadGeneration: number;
    state: OrgChartLoadState;
  }>({ focusedUserId, reloadGeneration, state: { status: "loading" } });
  const isCurrentRequest = requestState.focusedUserId === focusedUserId
    && requestState.reloadGeneration === reloadGeneration;
  const state = isCurrentRequest
    ? requestState.state
    : ({ status: "loading" } as const);
  if (!isCurrentRequest) {
    // Forget the old view immediately, including when navigation returns to
    // its ID before the intervening request has completed.
    setRequestState({ focusedUserId, reloadGeneration, state: { status: "loading" } });
  }

  useEffect(() => {
    const controller = new AbortController();
    const abortableRequest: ApiRequest = (input, init = {}) => request(input, {
      ...init,
      signal: controller.signal,
    });
    const load = focusedUserId === null
      ? loadOrgChart(abortableRequest)
      : loadFocusedOrgChart(abortableRequest, focusedUserId);

    void load.then((result) => {
      if (controller.signal.aborted) {
        return;
      }
      setRequestState({
        focusedUserId,
        reloadGeneration,
        state: result.status === "success"
          ? { status: "loaded", roots: result.roots }
          : { status: "error" },
      });
    });

    return () => {
      controller.abort();
    };
  }, [focusedUserId, reloadGeneration, request]);

  return state;
}
