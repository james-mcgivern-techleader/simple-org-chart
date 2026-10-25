import {
  Alert,
  Box,
  Button,
  CircularProgress,
  Paper,
  Stack,
  Step,
  StepLabel,
  Stepper,
  TextField,
  Typography,
} from "@mui/material";
import { useState, type FormEvent, type ReactElement } from "react";
import { useSession } from "../../auth/session-context";
import { ProfileForm } from "../profile/profile-form";
import type { ProfileInput } from "../profile/model";
import { useProfile } from "../profile/use-profile";
import { useJobRoles } from "../job-roles/use-job-roles";
import { useTeams } from "../teams/use-teams";
import { completeSetupProfile, createSetupJobRole, createSetupTeam, skipSetupTeam } from "./api";
import type { SetupOwnerState } from "./model";

const labels = ["Create a job role", "Add a team", "Complete your profile"];

export function SetupWizard({ setup: initialSetup }: { setup: SetupOwnerState }): ReactElement {
  const { request, refresh } = useSession();
  const [setup, setSetup] = useState(initialSetup);
  const [name, setName] = useState("");
  const [colour, setColour] = useState("#1976d2");
  const [error, setError] = useState(false);
  const [saving, setSaving] = useState(false);
  const profile = useProfile();
  const { state: teamsState } = useTeams("api");
  const { state: jobRolesState } = useJobRoles("api");
  const active = setup.step === "JOB_ROLE" ? 0 : setup.step === "TEAM" ? 1 : 2;

  async function submitCatalogue(event: FormEvent, team: boolean): Promise<void> {
    event.preventDefault();
    if (!name.trim() || saving) return;
    setSaving(true);
    setError(false);
    const result = team
      ? await createSetupTeam(request, { name, colour })
      : await createSetupJobRole(request, { name });
    setSaving(false);
    if (result.status === "success") {
      setSetup(result.setup);
      setName("");
    } else {
      setError(true);
    }
  }

  async function skip(): Promise<void> {
    if (saving) return;
    setSaving(true);
    setError(false);
    const result = await skipSetupTeam(request);
    setSaving(false);
    if (result.status === "success") {
      setSetup(result.setup);
    } else {
      setError(true);
    }
  }

  async function complete(input: ProfileInput): Promise<boolean> {
    setError(false);
    const result = await completeSetupProfile(request, input);
    if (result.status !== "success") {
      setError(true);
      return false;
    }
    setSetup(result.setup);
    await refresh();
    return true;
  }

  return (
    <Stack spacing={3} sx={{ maxWidth: 720, mx: "auto" }}>
      <Box>
        <Typography component="h1" variant="h2">Set up your organisation</Typography>
        <Typography color="text.secondary" sx={{ mt: 1 }}>
          Complete these steps before anyone else can use the application.
        </Typography>
      </Box>
      <Stepper activeStep={active}>
        {labels.map((label) => <Step key={label}><StepLabel>{label}</StepLabel></Step>)}
      </Stepper>
      {error && <Alert severity="error">We couldn’t save this step. Please try again.</Alert>}
      {active < 2 && (
        <Paper
          component="form"
          elevation={0}
          onSubmit={(event) => void submitCatalogue(event, active === 1)}
          sx={{ border: "1px solid", borderColor: "divider", p: { xs: 2.5, sm: 4 } }}
        >
          <Stack spacing={2}>
            <TextField
              disabled={saving}
              label={active === 0 ? "Job role name" : "Team name"}
              onChange={(event) => setName(event.target.value)}
              required
              slotProps={{ htmlInput: { maxLength: 200 } }}
              value={name}
            />
            {active === 1 && (
              <TextField
                disabled={saving}
                label="Team colour"
                onChange={(event) => setColour(event.target.value)}
                slotProps={{ htmlInput: { pattern: "#[0-9a-fA-F]{6}" } }}
                value={colour}
              />
            )}
            <Stack direction="row" spacing={2}>
              <Button disabled={!name.trim() || saving} type="submit" variant="contained">
                {saving ? "Saving…" : "Continue"}
              </Button>
              {active === 1 && (
                <Button disabled={saving} onClick={() => void skip()} type="button">
                  Skip this step
                </Button>
              )}
            </Stack>
          </Stack>
        </Paper>
      )}
      {active === 2 && profile.state.status === "loading" && (
        <Box sx={{ display: "grid", minHeight: 240, placeItems: "center" }}>
          <CircularProgress aria-label="Loading profile" />
        </Box>
      )}
      {active === 2 && profile.state.status === "error" && (
        <Alert severity="error">We couldn’t load your profile. Please try again.</Alert>
      )}
      {active === 2 && profile.state.status === "loaded" && (
        <ProfileForm
          initialInput={{ jobRoleId: setup.jobRoleId ?? null, teamId: setup.teamId ?? null }}
          jobRolesState={jobRolesState}
          profile={profile.state.profile}
          request={request}
          save={complete}
          saveStatus={error ? "error" : "idle"}
          submitLabel="Complete setup"
          successMessage="Setup complete."
          teamsState={teamsState}
        />
      )}
    </Stack>
  );
}
