import { useCallback, useEffect, useRef, useState } from "react";

import type { ApiRequest } from "../../auth/session";
import { useSession } from "../../auth/session-context";
import { listDirectoryPeople } from "./api";
import type { DirectoryPageData, DirectoryQuery } from "./model";

const SEARCH_DEBOUNCE_MS = 300;

export type DirectorySearchState =
  { status: "loading" } | { status: "loaded"; page: DirectoryPageData } | { status: "error" };

export type DirectorySearchController = {
  state: DirectorySearchState;
  retry: () => void;
};

export function useDirectorySearch({
  query,
  page,
  size,
}: DirectoryQuery): DirectorySearchController {
  const { request } = useSession();
  const [activeQuery, setActiveQuery] = useState<string | null>(null);
  const [settled, setSettled] = useState<{
    key: string;
    state: Exclude<DirectorySearchState, { status: "loading" }>;
  } | null>(null);
  const [retryVersion, setRetryVersion] = useState(0);
  const generation = useRef(0);
  const activeController = useRef<AbortController | null>(null);

  useEffect(() => {
    activeController.current?.abort();
    generation.current += 1;
    const timeout = window.setTimeout(
      () => setActiveQuery(query),
      query.length === 0 ? 0 : SEARCH_DEBOUNCE_MS,
    );
    return () => window.clearTimeout(timeout);
  }, [query]);

  const requestKey =
    activeQuery === null ? null : JSON.stringify([activeQuery, page, size, retryVersion]);

  useEffect(() => {
    if (activeQuery === null || requestKey === null || activeQuery !== query) return;
    const controller = new AbortController();
    activeController.current = controller;
    const requestGeneration = ++generation.current;
    const abortableRequest: ApiRequest = (input, init = {}) =>
      request(input, { ...init, signal: controller.signal });
    void listDirectoryPeople(abortableRequest, { query: activeQuery, page, size }).then(
      (result) => {
        if (controller.signal.aborted || generation.current !== requestGeneration) return;
        setSettled({
          key: requestKey,
          state:
            result.status === "success"
              ? { status: "loaded", page: result.page }
              : { status: "error" },
        });
      },
    );
    return () => {
      controller.abort();
      if (activeController.current === controller) activeController.current = null;
    };
  }, [activeQuery, page, query, request, requestKey, retryVersion, size]);

  const retry = useCallback(() => {
    activeController.current?.abort();
    generation.current += 1;
    setRetryVersion((version) => version + 1);
  }, []);

  const state: DirectorySearchState =
    activeQuery !== query || requestKey === null || settled?.key !== requestKey
      ? { status: "loading" }
      : settled.state;

  return { state, retry };
}
