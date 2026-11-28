import { Alert, Autocomplete, Button, Stack, TextField } from "@mui/material";
import type { ReactElement } from "react";

import type { TeamOption } from "./model";

export type { TeamOption } from "./model";

export type TeamOptionsState =
  { status: "loading" } | { status: "loaded"; teams: TeamOption[] } | { status: "error" };

type TeamPickerProps = {
  disabled: boolean;
  onTeamIdChange: (teamId: string | null) => void;
  teamId: string | null;
  teamsState: TeamOptionsState;
};

export function TeamPicker({
  disabled,
  onTeamIdChange,
  teamId,
  teamsState,
}: TeamPickerProps): ReactElement {
  const teams = teamsState.status === "loaded" ? teamsState.teams : [];
  const selectedTeam = teams.find((team) => team.id === teamId) ?? null;
  const unresolvedTeam =
    teamId !== null && teamsState.status !== "loading" && selectedTeam === null;

  return (
    <Stack spacing={1}>
      <Autocomplete
        disabled={disabled || teamsState.status === "error"}
        getOptionLabel={(option) => option.name}
        isOptionEqualToValue={(option, value) => option.id === value.id}
        loading={teamsState.status === "loading"}
        noOptionsText="No teams found"
        onChange={(_event, team) => onTeamIdChange(team?.id ?? null)}
        options={teams}
        renderInput={(parameters) => (
          <TextField {...parameters} label="Team" placeholder="Search teams" />
        )}
        value={selectedTeam}
      />

      {teamId !== null && !unresolvedTeam && (
        <Button
          disabled={disabled}
          onClick={() => onTeamIdChange(null)}
          size="small"
          sx={{ alignSelf: "flex-end" }}
        >
          Clear team
        </Button>
      )}

      {unresolvedTeam && (
        <Alert
          action={
            <Button
              color="inherit"
              disabled={disabled}
              onClick={() => onTeamIdChange(null)}
              size="small"
            >
              Clear team
            </Button>
          }
          severity="error"
        >
          We couldn’t resolve this team. The existing team will be kept unless you clear it.
        </Alert>
      )}

      {teamId === null && teamsState.status === "error" && (
        <Alert severity="error">We couldn’t load teams. Please try again.</Alert>
      )}
    </Stack>
  );
}
