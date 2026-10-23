import { Alert, Autocomplete, Button, Stack, TextField } from "@mui/material";
import type { ReactElement } from "react";

import type { JobRoleOption } from "./model";

export type { JobRoleOption } from "./model";

export type JobRoleOptionsState =
  | { status: "loading" }
  | { status: "loaded"; jobRoles: JobRoleOption[] }
  | { status: "error" };

type JobRolePickerProps = {
  disabled: boolean;
  jobRoleId: string | null;
  jobRolesState: JobRoleOptionsState;
  onJobRoleIdChange: (jobRoleId: string | null) => void;
};

export function JobRolePicker({
  disabled,
  jobRoleId,
  jobRolesState,
  onJobRoleIdChange,
}: JobRolePickerProps): ReactElement {
  const jobRoles = jobRolesState.status === "loaded" ? jobRolesState.jobRoles : [];
  const selectedJobRole = jobRoles.find((jobRole) => jobRole.id === jobRoleId) ?? null;
  const unresolvedJobRole = jobRoleId !== null
    && jobRolesState.status !== "loading"
    && selectedJobRole === null;

  return (
    <Stack spacing={1}>
      <Autocomplete
        disabled={disabled || jobRolesState.status !== "loaded"}
        getOptionLabel={(option) => option.name}
        isOptionEqualToValue={(option, value) => option.id === value.id}
        loading={jobRolesState.status === "loading"}
        noOptionsText="No job roles found"
        onChange={(_event, jobRole) => onJobRoleIdChange(jobRole?.id ?? null)}
        options={jobRoles}
        renderInput={(parameters) => (
          <TextField {...parameters} label="Job role" placeholder="Search job roles" />
        )}
        value={selectedJobRole}
      />

      {jobRoleId !== null && !unresolvedJobRole && (
        <Button
          disabled={disabled}
          onClick={() => onJobRoleIdChange(null)}
          size="small"
          sx={{ alignSelf: "flex-end" }}
        >
          Clear job role
        </Button>
      )}

      {unresolvedJobRole && (
        <Alert
          action={(
            <Button color="inherit" disabled={disabled} onClick={() => onJobRoleIdChange(null)} size="small">
              Clear job role
            </Button>
          )}
          severity="error"
        >
          We couldn’t resolve this job role. The existing job role will be kept unless you clear it.
        </Alert>
      )}

      {jobRoleId === null && jobRolesState.status === "error" && (
        <Alert severity="error">We couldn’t load job roles. Please try again.</Alert>
      )}
    </Stack>
  );
}
