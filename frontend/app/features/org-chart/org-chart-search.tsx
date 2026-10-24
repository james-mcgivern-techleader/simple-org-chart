import {
  Box,
  Button,
  FormControl,
  FormControlLabel,
  FormLabel,
  Radio,
  RadioGroup,
  Stack,
} from "@mui/material";
import { useState, type ReactElement } from "react";

import type { ApiRequest } from "../../auth/session";
import type { TeamSearchOption } from "../teams/model";
import { TeamSearchAutocomplete } from "../teams/team-search-autocomplete";
import type { UserSearchOption } from "../users/model";
import { UserSearchAutocomplete } from "../users/user-search-autocomplete";

export type OrgChartSearchMode = "user" | "team";

export type OrgChartSearchSelection =
  | { kind: "user"; option: UserSearchOption }
  | { kind: "team"; option: TeamSearchOption };

type OrgChartSearchProps = {
  disabled: boolean;
  mode: OrgChartSearchMode;
  onModeChange: (mode: OrgChartSearchMode) => void;
  onSearch: (selection: OrgChartSearchSelection) => void;
  request: ApiRequest;
  value: OrgChartSearchSelection | null;
  onValueChange: (selection: OrgChartSearchSelection | null) => void;
};

function selectionLabel(value: OrgChartSearchSelection | null): string {
  if (value === null) return "";
  return value.kind === "user" ? value.option.fullName : value.option.name;
}

export function OrgChartSearch({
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

  return (
    <Stack spacing={1.5}>
      <FormControl>
        <FormLabel id="org-chart-search-mode-label">Search by</FormLabel>
        <RadioGroup
          aria-labelledby="org-chart-search-mode-label"
          onChange={(_event, nextMode) => {
            if (nextMode !== "user" && nextMode !== "team") return;
            setInputValue(value === null ? inputValue : selectionLabel(value));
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

      <Stack
        component="form"
        direction={{ xs: "column", sm: "row" }}
        spacing={2}
        onSubmit={(event) => {
          event.preventDefault();
          if (!disabled && selectedValue !== null) onSearch(selectedValue);
        }}
        onKeyDown={(event) => {
          // Autocomplete consumes Enter for selection. A later Enter on the
          // closed, selected input explicitly submits through the same form.
          if (event.key === "Enter" && event.target instanceof HTMLInputElement
            && event.target.getAttribute("aria-expanded") !== "true"
            && !event.nativeEvent.isComposing && !disabled && selectedValue !== null) {
            event.preventDefault();
            event.currentTarget.requestSubmit();
          }
        }}
      >
        <Box sx={{ flex: 1 }}>
          {mode === "user" ? (
            <UserSearchAutocomplete
              key="user"
              disabled={disabled}
              initialInputValue={inputValue}
              onChange={(option) => onValueChange(option === null ? null : { kind: "user", option })}
              onInputValueChange={setInputValue}
              request={request}
              value={selectedValue?.kind === "user" ? selectedValue.option : null}
            />
          ) : (
            <TeamSearchAutocomplete
              key="team"
              disabled={disabled}
              initialInputValue={inputValue}
              onChange={(option) => onValueChange(option === null ? null : { kind: "team", option })}
              onInputValueChange={setInputValue}
              request={request}
              value={selectedValue?.kind === "team" ? selectedValue.option : null}
            />
          )}
        </Box>
        <Button disabled={disabled || selectedValue === null} type="submit" variant="contained" sx={{ alignSelf: "flex-start" }}>
          Search
        </Button>
      </Stack>
    </Stack>
  );
}
