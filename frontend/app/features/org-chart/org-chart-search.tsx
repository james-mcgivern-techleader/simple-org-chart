import {
  Alert,
  Autocomplete,
  Box,
  Button,
  CircularProgress,
  FormControl,
  FormControlLabel,
  FormLabel,
  Radio,
  RadioGroup,
  Stack,
  TextField,
  Typography,
} from "@mui/material";
import { useEffect, useRef, useState, type ReactElement } from "react";

import type { DirectoryPersonSummary } from "../../api/generated/types.gen";
import type { ApiRequest } from "../../auth/session";
import { listDirectoryPeople } from "../directory/api";
import { directoryDisplayName } from "../directory/model";
import type { TeamSearchOption } from "../teams/model";
import { TeamSearchAutocomplete } from "../teams/team-search-autocomplete";

export type OrgChartSearchMode = "user" | "team";

export type OrgChartSearchSelection =
  { kind: "user"; option: DirectoryPersonSummary } | { kind: "team"; option: TeamSearchOption };

type OrgChartSearchProps = {
  contextKey: string;
  disabled: boolean;
  mode: OrgChartSearchMode;
  onModeChange: (mode: OrgChartSearchMode) => void;
  onSearch: (selection: OrgChartSearchSelection) => void;
  request: ApiRequest;
  value: OrgChartSearchSelection | null;
  onValueChange: (selection: OrgChartSearchSelection | null) => void;
};

type DirectoryPersonSearchProps = {
  disabled: boolean;
  initialInputValue: string;
  onChange: (value: DirectoryPersonSummary | null) => void;
  onInputValueChange: (value: string) => void;
  request: ApiRequest;
  value: DirectoryPersonSummary | null;
};

type PersonSearchState = "idle" | "loading" | "loaded" | "error";

function directoryQueryIssue(query: string): string | undefined {
  if (/^\s/u.test(query)) return "Search cannot start with whitespace.";
  if (query.length > 200) return "Enter no more than 200 characters.";
  if (query.length > 0 && query.length < 3) return "Type at least 3 characters.";
  return undefined;
}

function DirectoryPersonSearch({
  disabled,
  initialInputValue,
  onChange,
  onInputValueChange,
  request,
  value,
}: DirectoryPersonSearchProps): ReactElement {
  const [query, setQuery] = useState("");
  const [options, setOptions] = useState<DirectoryPersonSummary[]>([]);
  const [searchState, setSearchState] = useState<PersonSearchState>("idle");
  const [retryVersion, setRetryVersion] = useState(0);
  const generation = useRef(0);
  const issue = directoryQueryIssue(query);

  useEffect(() => {
    const currentGeneration = ++generation.current;
    if (query.length < 3 || issue !== undefined) return;
    const controller = new AbortController();
    const abortable: ApiRequest = (input, init = {}) =>
      request(input, { ...init, signal: controller.signal });
    void listDirectoryPeople(abortable, { query, page: 0, size: 20 }).then((result) => {
      if (controller.signal.aborted || generation.current !== currentGeneration) return;
      if (result.status === "failure") {
        setSearchState("error");
        return;
      }
      setOptions(result.page.people);
      setSearchState("loaded");
    });
    return () => controller.abort();
  }, [issue, query, request, retryVersion]);

  const displayedInput = value === null ? initialInputValue : directoryDisplayName(value);
  return (
    <Stack spacing={1}>
      <Autocomplete
        disabled={disabled}
        filterOptions={(available) => available}
        getOptionLabel={directoryDisplayName}
        inputValue={displayedInput}
        isOptionEqualToValue={(option, selected) => option.personId === selected.personId}
        loading={searchState === "loading"}
        noOptionsText={searchState === "loaded" ? "No people found" : "Type a person name"}
        onChange={(_event, option) => {
          onChange(option);
          const nextValue = option === null ? "" : directoryDisplayName(option);
          setQuery("");
          setOptions([]);
          setSearchState("idle");
          onInputValueChange(nextValue);
        }}
        onInputChange={(_event, nextValue, reason) => {
          if (reason !== "input") return;
          if (value !== null && nextValue !== directoryDisplayName(value)) onChange(null);
          setQuery(nextValue);
          setOptions([]);
          setSearchState(
            nextValue.length >= 3 && directoryQueryIssue(nextValue) === undefined
              ? "loading"
              : "idle",
          );
          onInputValueChange(nextValue);
        }}
        onKeyDown={(event) => {
          if (event.key === "Enter" && searchState !== "loaded") event.preventDefault();
        }}
        options={options}
        renderInput={(parameters) => (
          <TextField
            {...parameters}
            error={issue !== undefined}
            helperText={issue ?? "Search the employee directory by name or profile details."}
            label="User name"
            slotProps={{
              htmlInput: parameters.slotProps.htmlInput,
              input: {
                ...parameters.slotProps.input,
                endAdornment: (
                  <>
                    {searchState === "loading" && (
                      <CircularProgress aria-label="Searching people" color="inherit" size={20} />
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
          <Box component="li" {...properties} key={option.personId}>
            <Stack>
              <Typography component="span" sx={{ fontWeight: 700 }}>
                {directoryDisplayName(option)}
              </Typography>
              <Typography component="span" color="text.secondary" variant="body2">
                {option.jobRole}
                {option.team === null ? "" : ` · ${option.team}`}
              </Typography>
            </Stack>
          </Box>
        )}
        value={value}
      />
      {searchState === "error" && (
        <Alert
          action={
            <Button
              color="inherit"
              onClick={() => {
                setSearchState("loading");
                setRetryVersion((version) => version + 1);
              }}
              size="small"
            >
              Retry people search
            </Button>
          }
          severity="error"
        >
          We couldn’t search the directory. Please try again.
        </Alert>
      )}
    </Stack>
  );
}

function selectionLabel(value: OrgChartSearchSelection | null): string {
  if (value === null) return "";
  return value.kind === "user" ? directoryDisplayName(value.option) : value.option.name;
}

export function OrgChartSearch({
  contextKey,
  disabled,
  mode,
  onModeChange,
  onSearch,
  request,
  value,
  onValueChange,
}: OrgChartSearchProps): ReactElement {
  const [inputValue, setInputValue] = useState(() => selectionLabel(value));
  const selectedValue = value?.kind === mode ? value : null;
  const previousContextKey = useRef(contextKey);
  const preserveNextContextChange = useRef(false);

  useEffect(() => {
    if (previousContextKey.current === contextKey) return;
    previousContextKey.current = contextKey;
    if (preserveNextContextChange.current) {
      preserveNextContextChange.current = false;
      return;
    }
    setInputValue(selectionLabel(value));
  }, [contextKey, value]);

  return (
    <Stack spacing={1.5}>
      <FormControl>
        <FormLabel id="org-chart-search-mode-label">Search by</FormLabel>
        <RadioGroup
          aria-labelledby="org-chart-search-mode-label"
          onChange={(_event, nextMode) => {
            if (nextMode !== "user" && nextMode !== "team") return;
            setInputValue(value === null ? inputValue : selectionLabel(value));
            preserveNextContextChange.current = true;
            onValueChange(null);
            onModeChange(nextMode);
          }}
          row
          value={mode}
        >
          <FormControlLabel control={<Radio />} label="User" value="user" />
          <FormControlLabel control={<Radio />} label="Team" value="team" />
        </RadioGroup>
      </FormControl>

      <Stack direction={{ xs: "column", sm: "row" }} spacing={2}>
        <Box sx={{ flex: 1 }}>
          {mode === "user" ? (
            <DirectoryPersonSearch
              key="user"
              disabled={disabled}
              initialInputValue={inputValue}
              onChange={(option) => {
                const selection = option === null ? null : { kind: "user" as const, option };
                onValueChange(selection);
                if (selection !== null) onSearch(selection);
              }}
              onInputValueChange={setInputValue}
              request={request}
              value={selectedValue?.kind === "user" ? selectedValue.option : null}
            />
          ) : (
            <TeamSearchAutocomplete
              key="team"
              disabled={disabled}
              initialInputValue={inputValue}
              onChange={(option) => {
                const selection = option === null ? null : { kind: "team" as const, option };
                onValueChange(selection);
                if (selection !== null) onSearch(selection);
              }}
              onInputValueChange={setInputValue}
              request={request}
              value={selectedValue?.kind === "team" ? selectedValue.option : null}
            />
          )}
        </Box>
      </Stack>
    </Stack>
  );
}
