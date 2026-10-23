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
import type { JobRoleOption } from "../job-roles/model";
import { useManagerSearch } from "./use-manager-search";

export type ManagerPickerProps = {
  disabled: boolean;
  editedUserId: string;
  initialManagerId: string | null;
  jobRoleNames: ReadonlyMap<JobRoleOption["id"], JobRoleOption["name"]>;
  onManagerIdChange: (managerId: string | null) => void;
  request: ApiRequest;
};

export function ManagerPicker({
  disabled,
  editedUserId,
  initialManagerId,
  jobRoleNames,
  onManagerIdChange,
  request,
}: ManagerPickerProps): ReactElement {
  const controller = useManagerSearch({
    editedUserId,
    initialManagerId,
    onManagerIdChange,
    request,
  });

  return (
    <Stack spacing={1}>
      <Autocomplete
        disabled={disabled}
        filterOptions={(available) => available}
        getOptionLabel={(option) => option.fullName}
        inputValue={controller.inputValue}
        isOptionEqualToValue={(option, value) => option.id === value.id}
        loading={controller.searchState === "loading"}
        noOptionsText={controller.searchState === "loaded" ? "No managers found" : "Type a manager name"}
        onChange={(_event, option) => {
          if (option === null) {
            controller.clear();
            return;
          }
          controller.change(option);
        }}
        onInputChange={(_event, value, reason) => {
          if (reason === "input") {
            controller.input(value);
          }
        }}
        options={controller.visibleOptions}
        renderInput={(parameters) => (
          <TextField
            {...parameters}
            error={controller.validationText !== undefined}
            helperText={controller.validationText ?? "Search by full name."}
            label="Manager name"
            slotProps={{
              htmlInput: parameters.slotProps.htmlInput,
              input: {
                ...parameters.slotProps.input,
                endAdornment: (
                  <>
                    {controller.searchState === "loading" && (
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
        value={controller.selectedOption}
      />

      {controller.resolutionState === "loading" && (
        <Typography aria-live="polite" color="text.secondary" variant="body2">
          Resolving current manager…
        </Typography>
      )}

      {controller.selectedOption && (
        <Stack direction="row" spacing={1} sx={{ alignItems: "center", justifyContent: "space-between" }}>
          <Stack direction="row" spacing={0.75} sx={{ color: "text.secondary" }}>
            <Typography component="span" color="inherit" variant="body2">
              {controller.selectedOption.email}
            </Typography>
            <Typography aria-hidden="true" component="span" color="inherit" variant="body2">·</Typography>
            <Typography component="span" color="inherit" variant="body2">
              {controller.selectedOption.jobRoleId === null
                ? "No job role"
                : jobRoleNames.get(controller.selectedOption.jobRoleId) ?? "Unknown job role"}
            </Typography>
          </Stack>
          <Button disabled={disabled} onClick={controller.clear} size="small">Clear manager</Button>
        </Stack>
      )}

      {controller.resolutionState === "error" && (
        <Alert
          action={<Button color="inherit" onClick={controller.clear} size="small">Clear manager</Button>}
          severity="error"
        >
          We couldn’t resolve this manager. The existing manager will be kept unless you clear it.
        </Alert>
      )}

      {controller.searchState === "error" && (
        <Alert
          action={<Button color="inherit" onClick={controller.retry} size="small">Retry manager search</Button>}
          severity="error"
        >
          We couldn’t search for managers. Please try again.
        </Alert>
      )}
    </Stack>
  );
}
