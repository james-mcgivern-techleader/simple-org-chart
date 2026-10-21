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
import { useEffect, useMemo, useState, type FormEvent, type ReactElement } from "react";
import { Link as RouterLink } from "react-router";

import { useSession } from "../auth/session-context";
import type { LocalRole } from "../auth/session";
import { JobRolePicker, type JobRoleOption, type JobRoleOptionsState } from "./job-role-picker";
import { ManagerPicker } from "./manager-picker";
import { TeamPicker, type TeamOption, type TeamOptionsState } from "./team-picker";

type Profile = {
  id: string;
  fullName: string;
  email: string;
  managerId: string | null;
  teamId: string | null;
  jobRoleId: string | null;
  roles: LocalRole[];
};

type ProfileState =
  | { status: "loading" }
  | { status: "loaded"; profile: Profile }
  | { status: "error" };

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null;
}

function decodeProfile(value: unknown): Profile | null {
  if (
    !isRecord(value)
    || typeof value.id !== "string"
    || typeof value.fullName !== "string"
    || typeof value.email !== "string"
    || (value.managerId !== null && typeof value.managerId !== "string")
    || (value.teamId !== null && typeof value.teamId !== "string")
    || (value.jobRoleId !== null && typeof value.jobRoleId !== "string")
    || !Array.isArray(value.roles)
    || !value.roles.every((role) => role === "USER" || role === "ADMIN")
  ) {
    return null;
  }
  return {
    id: value.id,
    fullName: value.fullName,
    email: value.email,
    managerId: value.managerId,
    teamId: value.teamId,
    jobRoleId: value.jobRoleId,
    roles: value.roles,
  };
}

function decodeTeams(value: unknown): TeamOption[] | null {
  if (!Array.isArray(value)) return null;
  const teams: TeamOption[] = [];
  for (const item of value) {
    if (!isRecord(item) || typeof item.id !== "string" || typeof item.name !== "string") {
      return null;
    }
    teams.push({ id: item.id, name: item.name });
  }
  return teams;
}

function decodeJobRoles(value: unknown): JobRoleOption[] | null {
  if (!Array.isArray(value)) return null;
  const jobRoles: JobRoleOption[] = [];
  for (const item of value) {
    if (!isRecord(item) || typeof item.id !== "string" || typeof item.name !== "string") {
      return null;
    }
    jobRoles.push({ id: item.id, name: item.name });
  }
  return jobRoles;
}

export function ProfileRoute(): ReactElement {
  const { request, refresh } = useSession();
  const [profileState, setProfileState] = useState<ProfileState>({ status: "loading" });
  const [teamsState, setTeamsState] = useState<TeamOptionsState>({ status: "loading" });
  const [jobRolesState, setJobRolesState] = useState<JobRoleOptionsState>({ status: "loading" });
  const [saving, setSaving] = useState(false);
  const [saveStatus, setSaveStatus] = useState<"idle" | "saved" | "error">("idle");

  useEffect(() => {
    let active = true;

    async function loadProfile(): Promise<void> {
      try {
        const result = await request("/api/profile");
        if (!active || result.kind !== "success") return;
        if (!result.response.ok) {
          setProfileState({ status: "error" });
          return;
        }
        const profile = decodeProfile(await result.response.json());
        setProfileState(profile ? { status: "loaded", profile } : { status: "error" });
      } catch {
        if (active) setProfileState({ status: "error" });
      }
    }

    async function loadTeams(): Promise<void> {
      try {
        const result = await request("/api/teams");
        if (!active || result.kind !== "success") return;
        if (!result.response.ok) {
          setTeamsState({ status: "error" });
          return;
        }
        const teams = decodeTeams(await result.response.json());
        setTeamsState(teams ? { status: "loaded", teams } : { status: "error" });
      } catch {
        if (active) setTeamsState({ status: "error" });
      }
    }

    async function loadJobRoles(): Promise<void> {
      try {
        const result = await request("/api/job-roles");
        if (!active || result.kind !== "success") return;
        if (!result.response.ok) {
          setJobRolesState({ status: "error" });
          return;
        }
        const jobRoles = decodeJobRoles(await result.response.json());
        setJobRolesState(jobRoles ? { status: "loaded", jobRoles } : { status: "error" });
      } catch {
        if (active) setJobRolesState({ status: "error" });
      }
    }

    void loadProfile();
    void loadTeams();
    void loadJobRoles();
    return () => {
      active = false;
    };
  }, [request]);

  const jobRoleNames = useMemo(() => new Map(
    jobRolesState.status === "loaded"
      ? jobRolesState.jobRoles.map((jobRole) => [jobRole.id, jobRole.name])
      : [],
  ), [jobRolesState]);

  function updateProfile(field: "fullName" | "managerId" | "teamId" | "jobRoleId", value: string | null): void {
    setProfileState((current) => current.status === "loaded"
      ? { status: "loaded", profile: { ...current.profile, [field]: value } }
      : current);
    setSaveStatus("idle");
  }

  async function saveProfile(event: FormEvent<HTMLFormElement>): Promise<void> {
    event.preventDefault();
    if (profileState.status !== "loaded") return;
    setSaving(true);
    setSaveStatus("idle");
    try {
      const { profile } = profileState;
      const result = await request("/api/profile", {
        method: "PUT",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          fullName: profile.fullName,
          managerId: profile.managerId,
          teamId: profile.teamId,
          jobRoleId: profile.jobRoleId,
        }),
      });
      if (result.kind !== "success" || !result.response.ok) {
        setSaveStatus("error");
        return;
      }
      const saved = decodeProfile(await result.response.json());
      if (!saved) {
        setSaveStatus("error");
        return;
      }
      setProfileState({ status: "loaded", profile: saved });
      await refresh();
      setSaveStatus("saved");
    } catch {
      setSaveStatus("error");
    } finally {
      setSaving(false);
    }
  }

  const cataloguesReady = teamsState.status === "loaded" && jobRolesState.status === "loaded";

  return (
    <Stack spacing={3} sx={{ maxWidth: 720, mx: "auto" }}>
      <Box>
        <MuiLink component={RouterLink} to="/" underline="hover">Back to home</MuiLink>
        <Typography component="h1" sx={{ mt: 1 }} variant="h2">Your profile</Typography>
        <Typography color="text.secondary" sx={{ mt: 1 }}>
          Keep your organisation details accurate and up to date.
        </Typography>
      </Box>

      {profileState.status === "loading" && (
        <Box sx={{ display: "grid", minHeight: 240, placeItems: "center" }}>
          <CircularProgress aria-label="Loading profile" />
        </Box>
      )}

      {profileState.status === "error" && (
        <Alert severity="error">We couldn’t load your profile. Please try again.</Alert>
      )}

      {profileState.status === "loaded" && (
        <Paper component="form" elevation={0} onSubmit={(event) => void saveProfile(event)} sx={{ border: "1px solid", borderColor: "divider", p: { xs: 2.5, sm: 4 } }}>
          <Stack spacing={2.5}>
            {saveStatus === "saved" && <Alert severity="success">Your profile has been updated.</Alert>}
            {saveStatus === "error" && (
              <Alert severity="error">We couldn’t save your profile. Please try again.</Alert>
            )}
            <TextField
              disabled={saving}
              fullWidth
              label="Full name"
              onChange={(event) => updateProfile("fullName", event.target.value)}
              required
              slotProps={{ htmlInput: { maxLength: 200 } }}
              value={profileState.profile.fullName}
            />
            <TextField
              fullWidth
              helperText="Your email is managed by your identity provider."
              label="Email"
              slotProps={{ htmlInput: { readOnly: true } }}
              value={profileState.profile.email}
            />
            <ManagerPicker
              disabled={saving}
              editedUserId={profileState.profile.id}
              initialManagerId={profileState.profile.managerId}
              jobRoleNames={jobRoleNames}
              onManagerIdChange={(managerId) => updateProfile("managerId", managerId)}
              request={request}
            />
            <TeamPicker
              disabled={saving}
              onTeamIdChange={(teamId) => updateProfile("teamId", teamId)}
              teamId={profileState.profile.teamId}
              teamsState={teamsState}
            />
            <JobRolePicker
              disabled={saving}
              jobRoleId={profileState.profile.jobRoleId}
              jobRolesState={jobRolesState}
              onJobRoleIdChange={(jobRoleId) => updateProfile("jobRoleId", jobRoleId)}
            />
            <Button
              disabled={saving || !cataloguesReady || profileState.profile.fullName.trim().length === 0}
              sx={{ alignSelf: "flex-start" }}
              type="submit"
              variant="contained"
            >
              {saving ? "Saving…" : "Save profile"}
            </Button>
          </Stack>
        </Paper>
      )}
    </Stack>
  );
}

export default ProfileRoute;
