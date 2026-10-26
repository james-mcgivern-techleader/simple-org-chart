import { Alert, Autocomplete, Stack, TextField } from "@mui/material";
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
  onJobRoleIdChange: (jobRoleId: string) => void;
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
      <Autocomplete<JobRoleOption, false, true, false>
        clearOnEscape={false}
        disableClearable
        disabled={disabled || jobRolesState.status !== "loaded"}
        getOptionLabel={(option) => option.name}
        isOptionEqualToValue={(option, value) => option.id === value.id}
        loading={jobRolesState.status === "loading"}
        noOptionsText="No job roles found"
        onChange={(_event, jobRole) => {
          if (jobRole !== null) {
            onJobRoleIdChange(jobRole.id);
          }
        }}
        options={jobRoles}
        renderInput={(parameters) => (
          <TextField {...parameters} label="Job role" placeholder="Search job roles" required />
        )}
        value={selectedJobRole ?? undefined}
      />

      {unresolvedJobRole && (
        <Alert severity="error">
          We couldn’t resolve this job role. Reload the page or contact an administrator.
        </Alert>
      )}

      {jobRoleId === null && jobRolesState.status === "error" && (
        <Alert severity="error">We couldn’t load job roles. Please try again.</Alert>
      )}
    </Stack>
  );
}
