import { Alert, Box, CircularProgress, Stack, Typography } from "@mui/material";
import type { ReactElement } from "react";

import { useSession } from "../../auth/session-context";
import { useJobRoles } from "../job-roles/use-job-roles";
import { useTeams } from "../teams/use-teams";
import { usePositionOptions } from "../positions/position-picker";
import { ProfileForm } from "./profile-form";
import { useProfile } from "./use-profile";

export function FirstLoginProfile(): ReactElement {
  const { request } = useSession();
  const profile = useProfile();
  const { state: teamsState } = useTeams("api");
  const { state: jobRolesState } = useJobRoles("api");
  const { state: positionsState } = usePositionOptions(request);

  return (
    <Stack spacing={3} sx={{ maxWidth: 720, mx: "auto" }}>
      <Box>
        <Typography
          color="primary"
          sx={{ fontWeight: 700, letterSpacing: "0.08em" }}
          variant="overline"
        >
          First sign-in
        </Typography>
        <Typography component="h1" variant="h2">
          Complete your profile
        </Typography>
        <Typography color="text.secondary" sx={{ mt: 1 }}>
          Review your details before entering the application. Your full name and job role are
          required.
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
          etag={profile.state.etag}
          jobRolesState={jobRolesState}
          profile={profile.state.profile}
          positionsState={positionsState}
          reload={profile.reload}
          save={profile.save}
          saveStatus={profile.state.saveStatus}
          submitLabel="Complete profile"
          teamsState={teamsState}
        />
      )}
    </Stack>
  );
}
