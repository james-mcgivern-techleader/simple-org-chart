import { useEffect, useMemo, useRef, useState } from "react";

import type { ApiRequest } from "../../auth/session";
import { searchUsers } from "./api";
import type { UserSearchOption } from "./model";
import { filterUserSearchOptions, userSearchIssue, userSearchSeed } from "./user-search";

export type UserSearchState = "idle" | "loading" | "loaded" | "error";

export type UserSearchController = {
  selectedOption: UserSearchOption | null;
  inputValue: string;
  visibleOptions: UserSearchOption[];
  searchState: UserSearchState;
  validationText: string | undefined;
  input: (value: string) => void;
  change: (option: UserSearchOption | null) => void;
  retry: () => void;
};

type UseUserSearchOptions = {
  initialInputValue?: string;
  onInputValueChange?: (value: string) => void;
  request: ApiRequest;
  value: UserSearchOption | null;
  onChange: (value: UserSearchOption | null) => void;
};

function validationText(query: string): string | undefined {
  const issue = userSearchIssue(query);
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

export function useUserSearch({
  initialInputValue = "",
  onInputValueChange,
  request,
  value,
  onChange,
}: UseUserSearchOptions): UserSearchController {
  const [inputValue, setInputValue] = useState(initialInputValue);
  const [searchQuery, setSearchQuery] = useState(initialInputValue);
  const [options, setOptions] = useState<UserSearchOption[]>([]);
  const [searchState, setSearchState] = useState<UserSearchState>("idle");
  const [retryVersion, setRetryVersion] = useState(0);
  const searchGeneration = useRef(0);
  const cache = useRef(new Map<string, UserSearchOption[]>());
  const initialSeed = userSearchSeed(initialInputValue);
  const rawSeeds = useRef(
    new Map<string, string>(
      initialSeed === null ? [] : [[initialSeed, initialInputValue.slice(0, 3)]],
    ),
  );

  const seed = userSearchSeed(searchQuery);

  useEffect(() => {
    const generation = ++searchGeneration.current;
    if (seed === null || cache.current.has(seed)) {
      return;
    }

    const controller = new AbortController();
    const rawSeed = rawSeeds.current.get(seed) ?? seed;
    const abortableRequest: ApiRequest = (input, init = {}) =>
      request(input, {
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
      cache.current.set(seed, result.users);
      setOptions(result.users);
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
    () => filterUserSearchOptions(options, searchQuery),
    [options, searchQuery],
  );

  function input(nextValue: string): void {
    if (value !== null && nextValue !== value.fullName) {
      onChange(null);
    }
    setInputValue(nextValue);
    onInputValueChange?.(nextValue);
    setSearchQuery(nextValue);
    const nextSeed = userSearchSeed(nextValue);
    if (nextSeed === null) {
      setOptions([]);
      setSearchState("idle");
      return;
    }
    if (cache.current.has(nextSeed)) {
      setOptions(cache.current.get(nextSeed) ?? []);
      setSearchState("loaded");
      return;
    }
    if (nextSeed !== seed) {
      rawSeeds.current.set(nextSeed, nextValue.slice(0, 3));
      setOptions([]);
      setSearchState("loading");
    }
  }

  function change(option: UserSearchOption | null): void {
    onChange(option);
    onInputValueChange?.(option?.fullName ?? "");
    setInputValue("");
    setSearchQuery("");
    setOptions([]);
    setSearchState("idle");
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
    selectedOption: value,
    inputValue: value?.fullName ?? inputValue,
    visibleOptions,
    searchState,
    validationText: validationText(searchQuery),
    input,
    change,
    retry,
  };
}
