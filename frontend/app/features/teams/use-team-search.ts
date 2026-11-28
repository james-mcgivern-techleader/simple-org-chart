import { useEffect, useMemo, useRef, useState } from "react";

import type { ApiRequest } from "../../auth/session";
import { searchIssue, searchSeed } from "../search/search-query";
import { searchTeams } from "./api";
import type { TeamSearchOption } from "./model";
import { filterTeamSearchOptions } from "./team-search";

export type TeamSearchState = "idle" | "loading" | "loaded" | "error";

export type TeamSearchController = {
  selectedOption: TeamSearchOption | null;
  inputValue: string;
  visibleOptions: TeamSearchOption[];
  searchState: TeamSearchState;
  validationText: string | undefined;
  input: (value: string) => void;
  change: (option: TeamSearchOption | null) => void;
  retry: () => void;
};

type UseTeamSearchOptions = {
  request: ApiRequest;
  value: TeamSearchOption | null;
  onChange: (value: TeamSearchOption | null) => void;
  initialInputValue?: string;
  onInputValueChange?: (value: string) => void;
};

function validationText(query: string): string | undefined {
  const issue = searchIssue(query);
  if (issue === "leading-whitespace") return "Search cannot start with whitespace.";
  if (issue === "too-long") return "Enter no more than 200 characters.";
  if (issue === "too-short" && query.length > 0) return "Type at least 3 characters.";
  return undefined;
}

export function useTeamSearch({
  request,
  value,
  onChange,
  initialInputValue = "",
  onInputValueChange,
}: UseTeamSearchOptions): TeamSearchController {
  const [inputValue, setInputValue] = useState(initialInputValue);
  const [searchQuery, setSearchQuery] = useState(initialInputValue);
  const [options, setOptions] = useState<TeamSearchOption[]>([]);
  const [searchState, setSearchState] = useState<TeamSearchState>("idle");
  const [retryVersion, setRetryVersion] = useState(0);
  const searchGeneration = useRef(0);
  const cache = useRef(new Map<string, TeamSearchOption[]>());
  const initialSeed = searchSeed(initialInputValue);
  const rawSeeds = useRef(
    new Map<string, string>(
      initialSeed === null ? [] : [[initialSeed, initialInputValue.slice(0, 3)]],
    ),
  );
  const seed = searchSeed(searchQuery);

  useEffect(() => {
    const generation = ++searchGeneration.current;
    if (seed === null || cache.current.has(seed)) return;
    const controller = new AbortController();
    const rawSeed = rawSeeds.current.get(seed) ?? seed;
    const abortableRequest: ApiRequest = (input, init = {}) =>
      request(input, {
        ...init,
        signal: controller.signal,
      });
    setSearchState("loading");
    void searchTeams(abortableRequest, rawSeed).then((result) => {
      if (searchGeneration.current !== generation) return;
      if (result.status === "failure") {
        setSearchState("error");
        return;
      }
      cache.current.set(seed, result.teams);
      setOptions(result.teams);
      setSearchState("loaded");
    });
    return () => {
      controller.abort();
      if (searchGeneration.current === generation) searchGeneration.current += 1;
    };
  }, [request, retryVersion, seed]);

  const visibleOptions = useMemo(
    () => filterTeamSearchOptions(options, searchQuery),
    [options, searchQuery],
  );

  function input(nextValue: string): void {
    if (value !== null && nextValue !== value.name) onChange(null);
    setInputValue(nextValue);
    onInputValueChange?.(nextValue);
    setSearchQuery(nextValue);
    const nextSeed = searchSeed(nextValue);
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

  function change(option: TeamSearchOption | null): void {
    onChange(option);
    onInputValueChange?.(option?.name ?? "");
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
    inputValue: value?.name ?? inputValue,
    visibleOptions,
    searchState,
    validationText: validationText(searchQuery),
    input,
    change,
    retry,
  };
}
