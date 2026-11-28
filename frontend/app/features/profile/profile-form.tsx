import { Alert, Button, Paper, Stack, TextField } from "@mui/material";
import { useMemo, useState, type FormEvent, type ReactElement } from "react";

import { REPORTING_CYCLE_MESSAGE } from "../../reporting-cycle";
import { JobRolePicker } from "../job-roles/job-role-picker";
import type { JobRoleLoadState } from "../job-roles/use-job-roles";
import { TeamPicker } from "../teams/team-picker";
import type { TeamLoadState } from "../teams/use-teams";
import { PositionPicker, type PositionOptionsState } from "../positions/position-picker";
import type { Profile, ProfileInput } from "./model";
import type { ProfileSaveStatus } from "./use-profile";

export type ProfileFormProps = {
  profile: Profile;
  saveStatus: ProfileSaveStatus;
  save: (input: ProfileInput) => Promise<boolean>;
  teamsState: TeamLoadState;
  jobRolesState: JobRoleLoadState;
  positionsState: PositionOptionsState;
  initialInput?: Partial<ProfileInput>;
  submitLabel?: string;
  successMessage?: string;
};

function toInput(profile: Profile, initialInput?: Partial<ProfileInput>): ProfileInput {
  const { fullName, managerPositionId, teamId, jobRoleId, supplierName } = profile;
  return { fullName, managerPositionId, teamId, jobRoleId, supplierName, ...initialInput };
}

// eslint-disable-next-line complexity -- legacy complexity debt
export function ProfileForm({
  profile,
  saveStatus,
  save,
  teamsState,
  jobRolesState,
  positionsState,
  initialInput,
  submitLabel = "Save profile",
  successMessage = "Your profile has been updated.",
}: ProfileFormProps): ReactElement {
  const [draftState, setDraftState] = useState(() => ({
    source: profile,
    input: toInput(profile, initialInput),
  }));
  const [editedSinceResult, setEditedSinceResult] = useState(false);
  if (draftState.source !== profile) {
    setDraftState({ source: profile, input: toInput(profile, initialInput) });
  }
  const draft = draftState.input;
  const saving = saveStatus === "saving";
  const cataloguesReady =
    teamsState.status === "loaded" &&
    jobRolesState.status === "loaded" &&
    positionsState.status === "loaded";
  const jobRoleNames = useMemo(
    () =>
      new Map(
        jobRolesState.status === "loaded"
          ? jobRolesState.jobRoles.map((jobRole) => [jobRole.id, jobRole.name])
          : [],
      ),
    [jobRolesState],
  );
  const roleReady = draft.jobRoleId !== null && jobRoleNames.has(draft.jobRoleId);
  const teamReady =
    draft.teamId === null ||
    (teamsState.status === "loaded" && teamsState.teams.some((team) => team.id === draft.teamId));
  const currentPositionReady =
    profile.positionId === null ||
    (positionsState.status === "loaded" &&
      positionsState.positions.some((position) => position.id === profile.positionId));
  const managerReady =
    draft.managerPositionId === null ||
    (positionsState.status === "loaded" &&
      positionsState.positions.some((position) => position.id === draft.managerPositionId));
  const canSubmit =
    cataloguesReady &&
    roleReady &&
    teamReady &&
    currentPositionReady &&
    managerReady &&
    draft.fullName.trim().length > 0 &&
    !saving;

  function updateProfile(field: keyof ProfileInput, value: string | null): void {
    setDraftState((current) => ({
      ...current,
      input: { ...current.input, [field]: value },
    }));
    setEditedSinceResult(true);
  }

  async function submit(event: FormEvent<HTMLFormElement>): Promise<void> {
    event.preventDefault();
    if (!canSubmit) return;
    setEditedSinceResult(false);
    await save(draft);
  }

  return (
    <Paper
      component="form"
      elevation={0}
      onSubmit={(event) => void submit(event)}
      sx={{ border: "1px solid", borderColor: "divider", p: { xs: 2.5, sm: 4 } }}
    >
      <Stack spacing={2.5}>
        {!editedSinceResult && saveStatus === "saved" && (
          <Alert severity="success">{successMessage}</Alert>
        )}
        {!editedSinceResult && saveStatus === "error" && (
          <Alert severity="error">We couldn’t save your profile. Please try again.</Alert>
        )}
        {!editedSinceResult && saveStatus === "reporting-cycle" && (
          <Alert severity="error">{REPORTING_CYCLE_MESSAGE}</Alert>
        )}
        {positionsState.status === "loaded" && !currentPositionReady && (
          <Alert severity="error">We couldn’t resolve your position. Reload the page.</Alert>
        )}
        <TextField
          disabled={saving}
          fullWidth
          label="Full name"
          onChange={(event) => updateProfile("fullName", event.target.value)}
          required
          slotProps={{ htmlInput: { maxLength: 200 } }}
          value={draft.fullName}
        />
        <TextField
          fullWidth
          helperText="Your email is managed by your identity provider."
          label="Email"
          slotProps={{ htmlInput: { readOnly: true } }}
          value={profile.email}
        />
        <TextField
          disabled={saving}
          fullWidth
          label="Supplier name"
          onChange={(event) => updateProfile("supplierName", event.target.value)}
          slotProps={{ htmlInput: { maxLength: 200 } }}
          value={draft.supplierName ?? ""}
        />
        <PositionPicker
          currentPositionId={profile.positionId}
          disabled={saving}
          label="Manager position"
          mode="manager"
          onPositionIdChange={(value) => updateProfile("managerPositionId", value)}
          positionId={draft.managerPositionId}
          positionsState={positionsState}
        />
        <TeamPicker
          disabled={saving}
          onTeamIdChange={(value) => updateProfile("teamId", value)}
          teamId={draft.teamId}
          teamsState={teamsState}
        />
        <JobRolePicker
          disabled={saving}
          jobRoleId={draft.jobRoleId}
          jobRolesState={jobRolesState}
          onJobRoleIdChange={(value) => updateProfile("jobRoleId", value)}
        />
        <Button
          disabled={!canSubmit}
          sx={{ alignSelf: "flex-start" }}
          type="submit"
          variant="contained"
        >
          {saving ? "Saving…" : submitLabel}
        </Button>
      </Stack>
    </Paper>
  );
}
