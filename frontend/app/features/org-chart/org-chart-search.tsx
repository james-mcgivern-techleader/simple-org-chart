import {
  Box,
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
        direction={{ xs: "column", sm: "row" }}
        spacing={2}
      >
        <Box sx={{ flex: 1 }}>
          {mode === "user" ? (
            <UserSearchAutocomplete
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
