import { useEffect, useState } from "react";

import type { ApiRequest } from "../../auth/session";
import { useSession } from "../../auth/session-context";
import { loadFocusedOrgChart, loadOrgChart } from "./api";
import type { UserTreeNode } from "./model";

export type OrgChartLoadState =
  | { status: "loading" }
  | { status: "loaded"; roots: UserTreeNode[] }
  | { status: "error" };

export function useOrgChart(focusedUserId: string | null = null): OrgChartLoadState {
  const { request } = useSession();
  const [requestState, setRequestState] = useState<{
    focusedUserId: string | null;
    state: OrgChartLoadState;
  }>({ focusedUserId, state: { status: "loading" } });
  const state = requestState.focusedUserId === focusedUserId
    ? requestState.state
    : ({ status: "loading" } as const);
  if (requestState.focusedUserId !== focusedUserId) {
    // Forget the old view immediately, including when navigation returns to
    // its ID before the intervening request has completed.
    setRequestState({ focusedUserId, state: { status: "loading" } });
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
        state: result.status === "success"
          ? { status: "loaded", roots: result.roots }
          : { status: "error" },
      });
    });

    return () => {
      controller.abort();
    };
  }, [focusedUserId, request]);

  return state;
}
