import { useEffect, useMemo, useRef, useState } from "react";

import type { ApiRequest } from "../../auth/session";
import { getUser, searchUsers } from "./api";
import { filterManagerOptions, managerSearchIssue, managerSearchSeed } from "./manager-search";
import type { ManagerOption } from "./model";

export type ManagerResolutionState = "idle" | "loading" | "resolved" | "error";
export type ManagerSearchState = "idle" | "loading" | "loaded" | "error";

export type ManagerSearchController = {
  selectedOption: ManagerOption | null;
  inputValue: string;
  visibleOptions: ManagerOption[];
  resolutionState: ManagerResolutionState;
  searchState: ManagerSearchState;
  validationText: string | undefined;
  input: (value: string) => void;
  change: (option: ManagerOption) => void;
  clear: () => void;
  retry: () => void;
};

type UseManagerSearchOptions = {
  editedUserId: string;
  initialManagerId: string | null;
  onManagerIdChange: (managerId: string | null) => void;
  request: ApiRequest;
};

function validationText(query: string): string | undefined {
  const issue = managerSearchIssue(query);
  if (issue === "leading-whitespace") {
    return "Search cannot start with whitespace.";
  }
  if (issue === "too-long") {
    return "Enter no more than 200 characters.";
  }
  if (issue === "too-short" && query.length > 0) {
    return "Type at least 3 characters.";
  }
  return undefined;
}

export function useManagerSearch({
  editedUserId,
  initialManagerId,
  onManagerIdChange,
  request,
}: UseManagerSearchOptions): ManagerSearchController {
  const initialManagerIdRef = useRef(initialManagerId);
  const [selectedOption, setSelectedOption] = useState<ManagerOption | null>(null);
  const [inputValue, setInputValue] = useState("");
  const [searchQuery, setSearchQuery] = useState("");
  const [options, setOptions] = useState<ManagerOption[]>([]);
  const [resolutionState, setResolutionState] = useState<ManagerResolutionState>(
    initialManagerId === null ? "idle" : "loading",
  );
  const [searchState, setSearchState] = useState<ManagerSearchState>("idle");
  const [retryVersion, setRetryVersion] = useState(0);
  const resolutionGeneration = useRef(0);
  const resolutionAbort = useRef<AbortController | null>(null);
  const searchGeneration = useRef(0);
  const cache = useRef(new Map<string, ManagerOption[]>());
  const rawSeeds = useRef(new Map<string, string>());

  useEffect(() => {
    const managerId = initialManagerIdRef.current;
    const generation = ++resolutionGeneration.current;
    resolutionAbort.current?.abort();

    if (managerId === null) {
      return;
    }

    const controller = new AbortController();
    resolutionAbort.current = controller;
    const abortableRequest: ApiRequest = (input, init = {}) => request(input, {
      ...init,
      signal: controller.signal,
    });

    void getUser(abortableRequest, managerId).then((result) => {
      if (resolutionGeneration.current !== generation) {
        return;
      }
      if (result.status === "failure") {
        setResolutionState("error");
        return;
      }
      const option = result.user;
      setSelectedOption(option);
      setInputValue(option.fullName);
      setResolutionState("resolved");
    });

    return () => {
      controller.abort();
      if (resolutionGeneration.current === generation) {
        resolutionGeneration.current += 1;
      }
    };
  }, [request]);

  const seed = managerSearchSeed(searchQuery);

  useEffect(() => {
    const generation = ++searchGeneration.current;
    if (seed === null || cache.current.has(seed)) {
      return;
    }

    const controller = new AbortController();
    const rawSeed = rawSeeds.current.get(seed) ?? seed;
    const abortableRequest: ApiRequest = (input, init = {}) => request(input, {
      ...init,
      signal: controller.signal,
    });

    void searchUsers(abortableRequest, rawSeed).then((result) => {
      if (searchGeneration.current !== generation) {
        return;
      }
      if (result.status === "failure") {
        setSearchState("error");
        return;
      }
      const managers = result.users.map(({ id, fullName, email, jobRoleId }) => ({
        id,
        fullName,
        email,
        jobRoleId,
      }));
      cache.current.set(seed, managers);
      setOptions(managers);
      setSearchState("loaded");
    });

    return () => {
      controller.abort();
      if (searchGeneration.current === generation) {
        searchGeneration.current += 1;
      }
    };
  }, [request, retryVersion, seed]);

  const visibleOptions = useMemo(
    () => filterManagerOptions(options, searchQuery, editedUserId),
    [editedUserId, options, searchQuery],
  );

  function cancelResolution(): void {
    resolutionGeneration.current += 1;
    resolutionAbort.current?.abort();
  }

  function clear(): void {
    cancelResolution();
    setSelectedOption(null);
    setInputValue("");
    setSearchQuery("");
    setOptions([]);
    setSearchState("idle");
    setResolutionState("idle");
    onManagerIdChange(null);
  }

  function input(value: string): void {
    if (value.length === 0) {
      clear();
      return;
    }
    cancelResolution();
    const nextSeed = managerSearchSeed(value);
    setSelectedOption(null);
    setInputValue(value);
    setSearchQuery(value);
    if (nextSeed === null) {
      setOptions([]);
      setSearchState("idle");
      return;
    }
    const cached = cache.current.get(nextSeed);
    if (cached) {
      setOptions(cached);
      setSearchState("loaded");
      return;
    }
    if (nextSeed !== seed) {
      rawSeeds.current.set(nextSeed, value.slice(0, 3));
      setOptions([]);
      setSearchState("loading");
    }
  }

  function change(option: ManagerOption): void {
    cancelResolution();
    setSelectedOption(option);
    setInputValue(option.fullName);
    setSearchQuery("");
    setOptions([]);
    setSearchState("idle");
    setResolutionState("resolved");
    onManagerIdChange(option.id);
  }

  function retry(): void {
    if (seed !== null) {
      cache.current.delete(seed);
      setOptions([]);
      setSearchState("loading");
      setRetryVersion((version) => version + 1);
    }
  }

  return {
    selectedOption,
    inputValue,
    visibleOptions,
    resolutionState,
    searchState,
    validationText: validationText(searchQuery),
    input,
    change,
    clear,
    retry,
  };
}
