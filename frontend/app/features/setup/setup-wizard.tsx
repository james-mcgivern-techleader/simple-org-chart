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
import { useState, type KeyboardEvent, type ReactElement } from "react";
import type { ApiRequest } from "../../auth/session";
import { useSession } from "../../auth/session-context";
import { REPORTING_CYCLE_MESSAGE } from "../../reporting-cycle";
import { ProfileForm } from "../profile/profile-form";
import type { ProfileDraft } from "../profile/model";
import { useProfile } from "../profile/use-profile";
import { useJobRoles } from "../job-roles/use-job-roles";
import { useTeams } from "../teams/use-teams";
import { usePositionOptions } from "../positions/position-picker";
import { listSetupPositionOptions } from "../positions/api";
import { completeSetupProfile, createSetupJobRole, createSetupTeam, skipSetupTeam } from "./api";
import type { SetupOwnerState } from "./model";

const labels = ["Create a job role", "Add a team", "Complete your profile"];

type SetupProfileStepProps = {
  setup: SetupOwnerState;
  request: ApiRequest;
  save: (input: ProfileDraft) => Promise<boolean>;
};

function SetupProfileStep({ setup, request, save }: SetupProfileStepProps): ReactElement {
  const profile = useProfile();
  const { state: teamsState } = useTeams("api");
  const { state: jobRolesState } = useJobRoles("api");
  const { state: positionsState } = usePositionOptions(request, listSetupPositionOptions);

  if (profile.state.status === "loading") {
    return (
      <Box sx={{ display: "grid", minHeight: 240, placeItems: "center" }}>
        <CircularProgress aria-label="Loading profile" />
      </Box>
    );
  }
  if (profile.state.status === "error") {
    return <Alert severity="error">We couldn’t load your profile. Please try again.</Alert>;
  }
  return (
    <ProfileForm
      initialInput={{ jobRoleId: setup.jobRoleId ?? null, teamId: setup.teamId ?? null }}
      etag={profile.state.etag}
      jobRolesState={jobRolesState}
      profile={profile.state.profile}
      positionsState={positionsState}
      reload={profile.reload}
      save={save}
      saveStatus="idle"
      submitLabel="Complete setup"
      successMessage="Setup complete."
      teamsState={teamsState}
    />
  );
}

export function SetupWizard({ setup: initialSetup }: { setup: SetupOwnerState }): ReactElement {
  const { request, refresh } = useSession();
  const [setup, setSetup] = useState(initialSetup);
  const [name, setName] = useState("");
  const [colour, setColour] = useState("#1976d2");
  const [error, setError] = useState<"generic" | "duplicate-job-role" | "reporting-cycle" | null>(
    null,
  );
  const [saving, setSaving] = useState(false);
  const active = setup.step === "JOB_ROLE" ? 0 : setup.step === "TEAM" ? 1 : 2;

  async function submitCatalogue(team: boolean): Promise<void> {
    if (!name.trim() || saving) return;
    setSaving(true);
    setError(null);
    const result = team
      ? await createSetupTeam(request, { name, colour })
      : await createSetupJobRole(request, { name });
    setSaving(false);
    if (result.status === "success") {
      setSetup(result.setup);
      setName("");
    } else {
      setError(result.status === "duplicate-job-role" ? "duplicate-job-role" : "generic");
    }
  }

  function submitCatalogueOnEnter(event: KeyboardEvent<HTMLElement>, team: boolean): void {
    if (event.key !== "Enter") return;
    event.preventDefault();
    void submitCatalogue(team);
  }

  async function skip(): Promise<void> {
    if (saving) return;
    setSaving(true);
    setError(null);
    const result = await skipSetupTeam(request);
    setSaving(false);
    if (result.status === "success") {
      setSetup(result.setup);
    } else {
      setError("generic");
    }
  }

  async function complete(input: ProfileDraft): Promise<boolean> {
    setError(null);
    const result = await completeSetupProfile(request, input);
    if (result.status !== "success") {
      setError(result.status === "reporting-cycle" ? "reporting-cycle" : "generic");
      return false;
    }
    setSetup(result.setup);
    await refresh();
    return true;
  }

  return (
    <Stack spacing={3} sx={{ maxWidth: 720, mx: "auto" }}>
      <Box>
        <Typography component="h1" variant="h2">
          Set up your organisation
        </Typography>
        <Typography color="text.secondary" sx={{ mt: 1 }}>
          Complete these steps before anyone else can use the application.
        </Typography>
      </Box>
      <Stepper activeStep={active}>
        {labels.map((label) => (
          <Step key={label}>
            <StepLabel>{label}</StepLabel>
          </Step>
        ))}
      </Stepper>
      {error && (
        <Alert severity="error">
          {error === "duplicate-job-role"
            ? "A job role with that name already exists."
            : error === "reporting-cycle"
              ? REPORTING_CYCLE_MESSAGE
              : "We couldn’t save this step. Please try again."}
        </Alert>
      )}
      {active < 2 && (
        <Paper
          elevation={0}
          sx={{ border: "1px solid", borderColor: "divider", p: { xs: 2.5, sm: 4 } }}
        >
          <Stack spacing={2}>
            <TextField
              disabled={saving}
              label={active === 0 ? "Job role name" : "Team name"}
              onChange={(event) => setName(event.target.value)}
              onKeyDown={(event) => submitCatalogueOnEnter(event, active === 1)}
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
              <Button
                disabled={!name.trim() || saving}
                onClick={() => void submitCatalogue(active === 1)}
                type="button"
                variant="contained"
              >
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
      {active === 2 && <SetupProfileStep request={request} save={complete} setup={setup} />}
    </Stack>
  );
}
