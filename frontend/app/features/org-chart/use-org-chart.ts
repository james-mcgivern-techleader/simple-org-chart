import { useEffect, useState } from "react";

import type { ApiRequest } from "../../auth/session";
import { useSession } from "../../auth/session-context";
import { loadOrgChart } from "./api";
import type { UserTreeNode } from "./model";

export type OrgChartLoadState =
  | { status: "loading" }
  | { status: "loaded"; roots: UserTreeNode[] }
  | { status: "error" };

export function useOrgChart(): OrgChartLoadState {
  const { request } = useSession();
  const [state, setState] = useState<OrgChartLoadState>({ status: "loading" });

  useEffect(() => {
    const controller = new AbortController();
    const abortableRequest: ApiRequest = (input, init = {}) => request(input, {
      ...init,
      signal: controller.signal,
    });

    void loadOrgChart(abortableRequest).then((result) => {
      if (controller.signal.aborted) {
        return;
      }
      setState(result.status === "success"
        ? { status: "loaded", roots: result.roots }
        : { status: "error" });
    });

    return () => {
      controller.abort();
    };
  }, [request]);

  return state;
}
