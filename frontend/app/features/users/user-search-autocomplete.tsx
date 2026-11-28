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
import type { UserSearchOption } from "./model";
import { useUserSearch } from "./use-user-search";

export type UserSearchAutocompleteProps = {
  disabled: boolean;
  initialInputValue?: string;
  onChange: (value: UserSearchOption | null) => void;
  onInputValueChange?: (value: string) => void;
  request: ApiRequest;
  value: UserSearchOption | null;
};

export function UserSearchAutocomplete({
  disabled,
  initialInputValue,
  onChange,
  onInputValueChange,
  request,
  value,
}: UserSearchAutocompleteProps): ReactElement {
  const controller = useUserSearch({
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
        getOptionLabel={(option) => option.fullName}
        inputValue={controller.inputValue}
        isOptionEqualToValue={(option, selected) => option.id === selected.id}
        loading={controller.searchState === "loading"}
        noOptionsText={controller.searchState === "loaded" ? "No users found" : "Type a user name"}
        onChange={(_event, option) => controller.change(option)}
        onInputChange={(_event, nextValue, reason) => {
          if (reason === "input") {
            controller.input(nextValue);
          }
        }}
        onKeyDown={(event) => {
          if (event.key === "Enter") {
            event.preventDefault();
          }
        }}
        options={controller.visibleOptions}
        renderInput={(parameters) => (
          <TextField
            {...parameters}
            error={controller.validationText !== undefined}
            helperText={controller.validationText ?? "Search by full name."}
            label="User name"
            slotProps={{
              htmlInput: parameters.slotProps.htmlInput,
              input: {
                ...parameters.slotProps.input,
                endAdornment: (
                  <>
                    {controller.searchState === "loading" && (
                      <CircularProgress aria-label="Searching users" color="inherit" size={20} />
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
              <Typography component="span" sx={{ fontWeight: 700 }}>
                {option.fullName}
              </Typography>
              <Typography component="span" color="text.secondary" variant="body2">
                {option.email}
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
              Retry user search
            </Button>
          }
          severity="error"
        >
          We couldn’t search for users. Please try again.
        </Alert>
      )}
    </Stack>
  );
}
