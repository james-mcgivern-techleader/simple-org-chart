import { Alert, Box, CircularProgress, Link as MuiLink, Stack, Typography } from "@mui/material";
import type { ReactElement } from "react";
import { Link as RouterLink } from "react-router";

import { useSession } from "../../auth/session-context";
import { useJobRoles } from "../job-roles/use-job-roles";
import { useTeams } from "../teams/use-teams";
import { usePositionOptions } from "../positions/position-picker";
import { ProfileForm } from "./profile-form";
import { useProfile } from "./use-profile";

export function ProfilePage(): ReactElement {
  const { request } = useSession();
  const profile = useProfile();
  const { state: teamsState } = useTeams("api");
  const { state: jobRolesState } = useJobRoles("api");
  const { state: positionsState } = usePositionOptions(request, jobRolesState, teamsState);

  return (
    <Stack spacing={3} sx={{ maxWidth: 720, mx: "auto" }}>
      <Box>
        <MuiLink component={RouterLink} to="/" underline="hover">
          Back to home
        </MuiLink>
        <Typography component="h1" sx={{ mt: 1 }} variant="h2">
          Your profile
        </Typography>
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
          positionsState={positionsState}
          save={profile.save}
          saveStatus={profile.state.saveStatus}
          teamsState={teamsState}
        />
      )}
    </Stack>
  );
}
