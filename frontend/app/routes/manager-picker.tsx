import {
  Alert,
  Autocomplete,
  Box,
  Button,
  CircularProgress,
  Stack,
  TextField,
  Typography,
} from "@mui/material";
import { useEffect, useMemo, useRef, useState, type ReactElement } from "react";

import type { ApiRequestResult } from "../auth/session";
import {
  decodeManagerOption,
  decodeManagerOptions,
  filterManagerOptions,
  managerSearchIssue,
  managerSearchSeed,
  type ManagerOption,
} from "./manager-search";

type Request = (
  input: RequestInfo | URL,
  init?: RequestInit,
) => Promise<ApiRequestResult>;

type ManagerPickerProps = {
  disabled: boolean;
  editedUserId: string;
  initialManagerId: string | null;
  jobRoleNames: ReadonlyMap<string, string>;
  onManagerIdChange: (managerId: string | null) => void;
  request: Request;
};

type ResolutionState = "idle" | "loading" | "resolved" | "error";
type SearchState = "idle" | "loading" | "loaded" | "error";

function isAbort(error: unknown): boolean {
  return error instanceof DOMException && error.name === "AbortError";
}

function validationMessage(query: string): string | undefined {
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

export function ManagerPicker({
  disabled,
  editedUserId,
  initialManagerId,
  jobRoleNames,
  onManagerIdChange,
  request,
}: ManagerPickerProps): ReactElement {
  const initialManagerIdRef = useRef(initialManagerId);
  const [selectedOption, setSelectedOption] = useState<ManagerOption | null>(null);
  const [inputValue, setInputValue] = useState("");
  const [searchQuery, setSearchQuery] = useState("");
  const [options, setOptions] = useState<ManagerOption[]>([]);
  const [resolutionState, setResolutionState] = useState<ResolutionState>(
    initialManagerId === null ? "idle" : "loading",
  );
  const [searchState, setSearchState] = useState<SearchState>("idle");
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
    const activeManagerId = managerId;

    const controller = new AbortController();
    resolutionAbort.current = controller;

    async function resolveManager(): Promise<void> {
      try {
        const result = await request(`/api/users/${encodeURIComponent(activeManagerId)}`, {
          method: "GET",
          signal: controller.signal,
        });
        if (resolutionGeneration.current !== generation) {
          return;
        }
        if (result.kind !== "success" || !result.response.ok) {
          setResolutionState("error");
          return;
        }
        const option = decodeManagerOption(await result.response.json());
        if (resolutionGeneration.current !== generation) {
          return;
        }
        if (!option) {
          setResolutionState("error");
          return;
        }
        setSelectedOption(option);
        setInputValue(option.fullName);
        setResolutionState("resolved");
      } catch (error) {
        if (resolutionGeneration.current === generation && !isAbort(error)) {
          setResolutionState("error");
        }
      }
    }

    void resolveManager();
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
    if (seed === null) {
      return;
    }
    const activeSeed = seed;

    const cached = cache.current.get(activeSeed);
    if (cached) {
      return;
    }

    const controller = new AbortController();
    const rawSeed = rawSeeds.current.get(activeSeed) ?? activeSeed;
    const searchParameters = new URLSearchParams({ query: rawSeed });

    async function searchManagers(): Promise<void> {
      try {
        const result = await request(`/api/users/search?${searchParameters.toString()}`, {
          method: "GET",
          signal: controller.signal,
        });
        if (searchGeneration.current !== generation) {
          return;
        }
        if (result.kind !== "success" || !result.response.ok) {
          setSearchState("error");
          return;
        }
        const decoded = decodeManagerOptions(await result.response.json());
        if (searchGeneration.current !== generation) {
          return;
        }
        if (!decoded) {
          setSearchState("error");
          return;
        }
        cache.current.set(activeSeed, decoded);
        setOptions(decoded);
        setSearchState("loaded");
      } catch (error) {
        if (searchGeneration.current === generation && !isAbort(error)) {
          setSearchState("error");
        }
      }
    }

    void searchManagers();
    return () => {
      controller.abort();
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

  function clearManager(): void {
    cancelResolution();
    setSelectedOption(null);
    setInputValue("");
    setSearchQuery("");
    setOptions([]);
    setSearchState("idle");
    setResolutionState("idle");
    onManagerIdChange(null);
  }

  function retrySearch(): void {
    if (seed !== null) {
      cache.current.delete(seed);
      setOptions([]);
      setSearchState("loading");
      setRetryVersion((version) => version + 1);
    }
  }

  const helperText = validationMessage(searchQuery);

  return (
    <Stack spacing={1}>
      <Autocomplete
        disabled={disabled}
        filterOptions={(available) => available}
        getOptionLabel={(option) => option.fullName}
        inputValue={inputValue}
        isOptionEqualToValue={(option, value) => option.id === value.id}
        loading={searchState === "loading"}
        noOptionsText={searchState === "loaded" ? "No managers found" : "Type a manager name"}
        onChange={(_event, option) => {
          if (option === null) {
            clearManager();
            return;
          }
          cancelResolution();
          setSelectedOption(option);
          setInputValue(option.fullName);
          setSearchQuery("");
          setOptions([]);
          setSearchState("idle");
          setResolutionState("resolved");
          onManagerIdChange(option.id);
        }}
        onInputChange={(_event, value, reason) => {
          if (reason !== "input") {
            return;
          }
          if (value.length === 0) {
            clearManager();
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
        }}
        options={visibleOptions}
        renderInput={(parameters) => (
          <TextField
            {...parameters}
            error={helperText !== undefined}
            helperText={helperText ?? "Search by full name."}
            label="Manager name"
            slotProps={{
              htmlInput: parameters.slotProps.htmlInput,
              input: {
                ...parameters.slotProps.input,
                endAdornment: (
                  <>
                    {searchState === "loading" && (
                      <CircularProgress aria-label="Searching managers" color="inherit" size={20} />
                    )}
                    {parameters.slotProps.input.endAdornment}
                  </>
                ),
              },
              inputLabel: parameters.slotProps.inputLabel,
            }}
          />
        )}
        renderOption={(properties, option) => (
          <Box component="li" {...properties} key={option.id}>
            <Stack>
              <Typography component="span" sx={{ fontWeight: 700 }}>{option.fullName}</Typography>
              <Typography component="span" color="text.secondary" variant="body2">
                {option.email} · {option.jobRoleId === null
                  ? "No job role"
                  : jobRoleNames.get(option.jobRoleId) ?? "Unknown job role"}
              </Typography>
            </Stack>
          </Box>
        )}
        value={selectedOption}
      />

      {resolutionState === "loading" && (
        <Typography aria-live="polite" color="text.secondary" variant="body2">
          Resolving current manager…
        </Typography>
      )}

      {selectedOption && (
        <Stack direction="row" spacing={1} sx={{ alignItems: "center", justifyContent: "space-between" }}>
          <Stack direction="row" spacing={0.75} sx={{ color: "text.secondary" }}>
            <Typography component="span" color="inherit" variant="body2">
              {selectedOption.email}
            </Typography>
            <Typography aria-hidden="true" component="span" color="inherit" variant="body2">·</Typography>
            <Typography component="span" color="inherit" variant="body2">
              {selectedOption.jobRoleId === null
                ? "No job role"
                : jobRoleNames.get(selectedOption.jobRoleId) ?? "Unknown job role"}
            </Typography>
          </Stack>
          <Button disabled={disabled} onClick={clearManager} size="small">Clear manager</Button>
        </Stack>
      )}

      {resolutionState === "error" && (
        <Alert
          action={<Button color="inherit" onClick={clearManager} size="small">Clear manager</Button>}
          severity="error"
        >
          We couldn’t resolve this manager. The existing manager will be kept unless you clear it.
        </Alert>
      )}

      {searchState === "error" && (
        <Alert
          action={<Button color="inherit" onClick={retrySearch} size="small">Retry manager search</Button>}
          severity="error"
        >
          We couldn’t search for managers. Please try again.
        </Alert>
      )}
    </Stack>
  );
}
