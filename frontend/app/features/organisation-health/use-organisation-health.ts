import { useCallback, useEffect, useState } from "react";

import type { ApiRequest } from "../../auth/session";
import { useSession } from "../../auth/session-context";
import { loadOrganisationHealth } from "./api";
import type { OrganisationHealth } from "./model";

export type OrganisationHealthLoadState =
  { status: "loading" } | { status: "loaded"; health: OrganisationHealth } | { status: "error" };

export function useOrganisationHealth(): {
  state: OrganisationHealthLoadState;
  retry: () => void;
} {
  const { request } = useSession();
  const [state, setState] = useState<OrganisationHealthLoadState>({ status: "loading" });
  const [generation, setGeneration] = useState(0);

  useEffect(() => {
    const controller = new AbortController();
    const abortableRequest: ApiRequest = (input, init = {}) =>
      request(input, {
        ...init,
        signal: controller.signal,
      });

    void loadOrganisationHealth(abortableRequest).then((result) => {
      if (controller.signal.aborted) return;
      setState(
        result.status === "success"
          ? { status: "loaded", health: result.health }
          : { status: "error" },
      );
    });

    return () => controller.abort();
  }, [generation, request]);

  const retry = useCallback(() => {
    setState({ status: "loading" });
    setGeneration((current) => current + 1);
  }, []);

  return { state, retry };
}
