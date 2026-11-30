import { useCallback, useEffect, useRef, useState } from "react";

import type { ApiRequest } from "../../auth/session";
import type { DirectoryPersonDetail } from "../../api/generated/types.gen";
import { useSession } from "../../auth/session-context";
import { getDirectoryPerson } from "./api";

export type DirectoryPersonState =
  | { status: "loading" }
  | { status: "loaded"; detail: DirectoryPersonDetail }
  | { status: "unavailable" }
  | { status: "error" };

export function useDirectoryPerson(personId: string): {
  state: DirectoryPersonState;
  retry: () => void;
} {
  const { request } = useSession();
  const [retryVersion, setRetryVersion] = useState(0);
  const [settled, setSettled] = useState<{
    key: string;
    state: Exclude<DirectoryPersonState, { status: "loading" }>;
  } | null>(null);
  const generation = useRef(0);
  const key = `${personId}:${retryVersion}`;

  useEffect(() => {
    const controller = new AbortController();
    const requestGeneration = ++generation.current;
    const abortableRequest: ApiRequest = (input, init = {}) =>
      request(input, { ...init, signal: controller.signal });
    void getDirectoryPerson(abortableRequest, personId).then((result) => {
      if (controller.signal.aborted || generation.current !== requestGeneration) return;
      const state: Exclude<DirectoryPersonState, { status: "loading" }> =
        result.status === "success"
          ? { status: "loaded", detail: result.detail }
          : result.status === "unavailable"
            ? { status: "unavailable" }
            : { status: "error" };
      setSettled({ key, state });
    });
    return () => controller.abort();
  }, [key, personId, request, retryVersion]);

  const retry = useCallback(() => setRetryVersion((version) => version + 1), []);
  return { state: settled?.key === key ? settled.state : { status: "loading" }, retry };
}
