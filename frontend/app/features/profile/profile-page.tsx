import {
  Alert,
  Box,
  Button,
  CircularProgress,
  Link as MuiLink,
  Paper,
  Stack,
  TextField,
  Typography,
} from "@mui/material";
import { useMemo, useState, type FormEvent, type ReactElement } from "react";
import { Link as RouterLink } from "react-router";

import type { ApiRequest } from "../../auth/session";
import { useSession } from "../../auth/session-context";
import { JobRolePicker } from "../job-roles/job-role-picker";
import { useJobRoles, type JobRoleLoadState } from "../job-roles/use-job-roles";
import { TeamPicker } from "../teams/team-picker";
import { useTeams, type TeamLoadState } from "../teams/use-teams";
import { ManagerPicker } from "../users/manager-picker";
import type { Profile, ProfileInput } from "./model";
import { useProfile, type ProfileSaveStatus } from "./use-profile";

type ProfileFormProps = {
  profile: Profile;
  saveStatus: ProfileSaveStatus;
  save: (input: ProfileInput) => Promise<boolean>;
  request: ApiRequest;
  teamsState: TeamLoadState;
  jobRolesState: JobRoleLoadState;
};

function toInput(profile: Profile): ProfileInput {
  const { fullName, managerId, teamId, jobRoleId, supplierName } = profile;
  return { fullName, managerId, teamId, jobRoleId, supplierName };
}

function ProfileForm({
  profile,
  saveStatus,
  save,
  request,
  teamsState,
  jobRolesState,
}: ProfileFormProps): ReactElement {
  const [draftState, setDraftState] = useState(() => ({
    source: profile,
    input: toInput(profile),
  }));
  const [editedSinceResult, setEditedSinceResult] = useState(false);
  if (draftState.source !== profile) {
    setDraftState({ source: profile, input: toInput(profile) });
  }
  const draft = draftState.input;
  const saving = saveStatus === "saving";
  const cataloguesReady = teamsState.status === "loaded" && jobRolesState.status === "loaded";
  const jobRoleNames = useMemo(() => new Map(
    jobRolesState.status === "loaded"
      ? jobRolesState.jobRoles.map((jobRole) => [jobRole.id, jobRole.name])
      : [],
  ), [jobRolesState]);

  function updateProfile(field: keyof ProfileInput, value: string | null): void {
    setDraftState((current) => ({
      ...current,
      input: { ...current.input, [field]: value },
    }));
    setEditedSinceResult(true);
  }

  async function submit(event: FormEvent<HTMLFormElement>): Promise<void> {
    event.preventDefault();
    if (!cataloguesReady || draft.fullName.trim().length === 0 || saving) {
      return;
    }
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
          <Alert severity="success">Your profile has been updated.</Alert>
        )}
        {!editedSinceResult && saveStatus === "error" && (
          <Alert severity="error">We couldn’t save your profile. Please try again.</Alert>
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
        <ManagerPicker
          disabled={saving}
          editedUserId={profile.id}
          initialManagerId={draft.managerId}
          jobRoleNames={jobRoleNames}
          onManagerIdChange={(managerId) => updateProfile("managerId", managerId)}
          request={request}
        />
        <TeamPicker
          disabled={saving}
          onTeamIdChange={(teamId) => updateProfile("teamId", teamId)}
          teamId={draft.teamId}
          teamsState={teamsState}
        />
        <JobRolePicker
          disabled={saving}
          jobRoleId={draft.jobRoleId}
          jobRolesState={jobRolesState}
          onJobRoleIdChange={(jobRoleId) => updateProfile("jobRoleId", jobRoleId)}
        />
        <Button
          disabled={saving || !cataloguesReady || draft.fullName.trim().length === 0}
          sx={{ alignSelf: "flex-start" }}
          type="submit"
          variant="contained"
        >
          {saving ? "Saving…" : "Save profile"}
        </Button>
      </Stack>
    </Paper>
  );
}

export function ProfilePage(): ReactElement {
  const { request } = useSession();
  const profile = useProfile();
  const { state: teamsState } = useTeams("api");
  const { state: jobRolesState } = useJobRoles("api");

  return (
    <Stack spacing={3} sx={{ maxWidth: 720, mx: "auto" }}>
      <Box>
        <MuiLink component={RouterLink} to="/" underline="hover">Back to home</MuiLink>
        <Typography component="h1" sx={{ mt: 1 }} variant="h2">Your profile</Typography>
        <Typography color="text.secondary" sx={{ mt: 1 }}>
          Keep your organisation details accurate and up to date.
        </Typography>
      </Box>

      {profile.state.status === "loading" && (
        <Box sx={{ display: "grid", minHeight: 240, placeItems: "center" }}>
          <CircularProgress aria-label="Loading profile" />
        </Box>
      )}

      {profile.state.status === "error" && (
        <Alert severity="error">We couldn’t load your profile. Please try again.</Alert>
      )}

      {profile.state.status === "loaded" && (
        <ProfileForm
          jobRolesState={jobRolesState}
          profile={profile.state.profile}
          request={request}
          save={profile.save}
          saveStatus={profile.state.saveStatus}
          teamsState={teamsState}
        />
      )}
    </Stack>
  );
}
