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
import type { ReactElement } from "react";

import type { ApiRequest } from "../../auth/session";
import type { TeamSearchOption } from "./model";
import { useTeamSearch } from "./use-team-search";

export type TeamSearchAutocompleteProps = {
  disabled: boolean;
  initialInputValue?: string;
  onChange: (value: TeamSearchOption | null) => void;
  onInputValueChange?: (value: string) => void;
  request: ApiRequest;
  value: TeamSearchOption | null;
};

export function TeamSearchAutocomplete({
  disabled,
  initialInputValue,
  onChange,
  onInputValueChange,
  request,
  value,
}: TeamSearchAutocompleteProps): ReactElement {
  const controller = useTeamSearch({
    initialInputValue,
    onChange,
    onInputValueChange,
    request,
    value,
  });

  return (
    <Stack spacing={1}>
      <Autocomplete
        disabled={disabled}
        filterOptions={(available) => available}
        getOptionLabel={(option) => option.name}
        inputValue={controller.inputValue}
        isOptionEqualToValue={(option, selected) => option.id === selected.id}
        loading={controller.searchState === "loading"}
        noOptionsText={controller.searchState === "loaded" ? "No teams found" : "Type a team name"}
        onChange={(_event, option) => controller.change(option)}
        onInputChange={(_event, nextValue, reason) => {
          if (reason === "input") controller.input(nextValue);
        }}
        onKeyDown={(event) => {
          if (event.key === "Enter") event.preventDefault();
        }}
        options={controller.visibleOptions}
        renderInput={(parameters) => (
          <TextField
            {...parameters}
            error={controller.validationText !== undefined}
            helperText={controller.validationText ?? "Search by team name."}
            label="Team name"
            slotProps={{
              htmlInput: parameters.slotProps.htmlInput,
              input: {
                ...parameters.slotProps.input,
                endAdornment: (
                  <>
                    {controller.searchState === "loading" && (
                      <CircularProgress aria-label="Searching teams" color="inherit" size={20} />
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
            <Stack direction="row" spacing={1} sx={{ alignItems: "center" }}>
              <Box
                aria-label={`${option.name} colour ${option.colour}`}
                role="img"
                sx={{
                  backgroundColor: option.colour,
                  border: 1,
                  borderColor: "divider",
                  height: 16,
                  width: 16,
                }}
              />
              <Typography component="span" sx={{ fontWeight: 700 }}>
                {option.name}
              </Typography>
              <Typography component="span" color="text.secondary" variant="body2">
                {option.colour}
              </Typography>
            </Stack>
          </Box>
        )}
        value={controller.selectedOption}
      />

      {controller.searchState === "error" && (
        <Alert
          action={
            <Button color="inherit" onClick={controller.retry} size="small">
              Retry team search
            </Button>
          }
          severity="error"
        >
          We couldn’t search for teams. Please try again.
        </Alert>
      )}
    </Stack>
  );
}
