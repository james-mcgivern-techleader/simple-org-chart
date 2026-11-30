import { Alert, Box, CircularProgress, Link as MuiLink, Stack, Typography } from "@mui/material";
import { useState, type ReactElement } from "react";
import { Link as RouterLink } from "react-router";

import { useSession } from "../../auth/session-context";
import { useJobRoles } from "../job-roles/use-job-roles";
import { useTeams } from "../teams/use-teams";
import { usePositionOptions } from "../positions/position-picker";
import { ProfileForm } from "./profile-form";
import { ProfilePhotoEditor } from "./profile-photo-editor";
import { useProfile } from "./use-profile";

export function ProfilePage(): ReactElement {
  const { request } = useSession();
  const profile = useProfile();
  const { state: teamsState } = useTeams("api");
  const { state: jobRolesState } = useJobRoles("api");
  const { state: positionsState } = usePositionOptions(request);
  const [photoRevision, setPhotoRevision] = useState(0);
  const [photoBusy, setPhotoBusy] = useState(false);

  async function uploadPhoto(file: File): Promise<boolean> {
    const success = await profile.uploadPhoto(file);
    if (success) setPhotoRevision((current) => current + 1);
    return success;
  }

  async function removePhoto(): Promise<boolean> {
    const success = await profile.removePhoto();
    if (success) setPhotoRevision((current) => current + 1);
    return success;
  }

  return (
    <Stack spacing={3} sx={{ maxWidth: 880, mx: "auto" }}>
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
        <>
          <ProfilePhotoEditor
            disabled={profile.state.saveStatus === "saving"}
            fullName={profile.state.profile.fullName}
            onOperationChange={setPhotoBusy}
            onRemove={removePhoto}
            onUpload={uploadPhoto}
            photoUrl={profile.state.profile.profile.photoUrl}
          />
          <ProfileForm
            etag={profile.state.etag}
            externalBusy={photoBusy}
            jobRolesState={jobRolesState}
            profile={profile.state.profile}
            positionsState={positionsState}
            photoRevision={photoRevision}
            reload={profile.reload}
            save={profile.save}
            saveStatus={profile.state.saveStatus}
            teamsState={teamsState}
          />
        </>
      )}
    </Stack>
  );
}
