import {
  Alert,
  Box,
  Button,
  CircularProgress,
  Dialog,
  DialogActions,
  DialogContent,
  DialogTitle,
  IconButton,
  Link as MuiLink,
  Paper,
  Stack,
  SvgIcon,
  Table,
  TableBody,
  TableCell,
  TableContainer,
  TableHead,
  TableRow,
  TextField,
  Typography,
} from "@mui/material";
import { useEffect, useState, type FormEvent, type ReactElement } from "react";
import { Link as RouterLink } from "react-router";

import { useSession } from "../auth/session-context";

type Team = {
  id: string;
  name: string;
  colour: string;
};

const DEFAULT_TEAM_COLOUR = "#ffffff";
const TEAM_COLOUR_PATTERN = /^#[0-9a-f]{6}$/;
const TEAM_COLOUR_INPUT_PATTERN = /^#[0-9a-f]{6}$/i;

type LoadState =
  | { status: "loading" }
  | { status: "loaded"; teams: Team[] }
  | { status: "error" };

type TeamDialogState =
  | { mode: "create" }
  | { mode: "edit"; team: Team };

function decodeTeams(value: unknown): Team[] | null {
  if (!Array.isArray(value)) {
    return null;
  }
  const teams: Team[] = [];
  for (const item of value) {
    if (
      typeof item !== "object" ||
      item === null ||
      typeof (item as Record<string, unknown>).id !== "string" ||
      typeof (item as Record<string, unknown>).name !== "string" ||
      typeof (item as Record<string, unknown>).colour !== "string" ||
      !TEAM_COLOUR_PATTERN.test((item as Record<string, unknown>).colour as string)
    ) {
      return null;
    }
    teams.push({
      id: (item as Record<string, unknown>).id as string,
      name: (item as Record<string, unknown>).name as string,
      colour: (item as Record<string, unknown>).colour as string,
    });
  }
  return teams;
}

export function TeamsRoute(): ReactElement {
  const { request, session } = useSession();
  const isAdmin = session.authenticated && session.user.roles.includes("ADMIN");
  const [loadState, setLoadState] = useState<LoadState>({ status: "loading" });
  const [teamDialog, setTeamDialog] = useState<TeamDialogState | null>(null);
  const [draftName, setDraftName] = useState("");
  const [draftColour, setDraftColour] = useState(DEFAULT_TEAM_COLOUR);
  const [selectedColour, setSelectedColour] = useState(DEFAULT_TEAM_COLOUR);
  const [saving, setSaving] = useState(false);
  const [saveError, setSaveError] = useState(false);
  const isDraftColourValid = TEAM_COLOUR_INPUT_PATTERN.test(draftColour);

  function openCreateDialog(): void {
    setTeamDialog({ mode: "create" });
    setDraftName("");
    setDraftColour(DEFAULT_TEAM_COLOUR);
    setSelectedColour(DEFAULT_TEAM_COLOUR);
    setSaveError(false);
  }

  function openEditDialog(team: Team): void {
    setTeamDialog({ mode: "edit", team });
    setDraftName(team.name);
    setDraftColour(team.colour);
    setSelectedColour(team.colour);
    setSaveError(false);
  }

  function closeTeamDialog(): void {
    if (saving) {
      return;
    }
    setTeamDialog(null);
    setDraftName("");
    setDraftColour(DEFAULT_TEAM_COLOUR);
    setSelectedColour(DEFAULT_TEAM_COLOUR);
    setSaveError(false);
  }

  function updateRawColour(colour: string): void {
    setDraftColour(colour);
    if (TEAM_COLOUR_INPUT_PATTERN.test(colour)) {
      setSelectedColour(colour.toLowerCase());
    }
  }

  function updateSelectedColour(colour: string): void {
    setSelectedColour(colour);
    setDraftColour(colour);
  }

  async function saveTeam(event: FormEvent<HTMLFormElement>): Promise<void> {
    event.preventDefault();
    if (!teamDialog || !isDraftColourValid) {
      return;
    }
    setSaving(true);
    setSaveError(false);
    try {
      const isCreating = teamDialog.mode === "create";
      const result = await request(
        isCreating ? "/api/teams" : `/api/teams/${teamDialog.team.id}`,
        {
          method: isCreating ? "POST" : "PUT",
          headers: {
            Accept: "application/json",
            "Content-Type": "application/json",
          },
          body: JSON.stringify({ name: draftName, colour: draftColour }),
        },
      );
      if (result.kind !== "success" || !result.response.ok) {
        setSaveError(true);
        return;
      }
      const decoded = decodeTeams([await result.response.json()]);
      if (!decoded) {
        setSaveError(true);
        return;
      }
      const updatedTeam = decoded[0];
      setLoadState((current) => current.status === "loaded"
        ? {
            status: "loaded",
            teams: (isCreating
              ? [...current.teams, updatedTeam]
              : current.teams.map((team) => team.id === updatedTeam.id ? updatedTeam : team))
              .sort((left, right) => left.name.localeCompare(right.name)),
          }
        : current);
      setTeamDialog(null);
      setDraftName("");
      setDraftColour(DEFAULT_TEAM_COLOUR);
      setSelectedColour(DEFAULT_TEAM_COLOUR);
    } catch {
      setSaveError(true);
    } finally {
      setSaving(false);
    }
  }

  useEffect(() => {
    let active = true;
    if (!isAdmin) {
      return () => {
        active = false;
      };
    }
    void request("/api/teams")
      .then(async (result) => {
        if (!active) {
          return;
        }
        if (result.kind !== "success" || !result.response.ok) {
          setLoadState({ status: "error" });
          return;
        }
        const payload = decodeTeams(await result.response.json());
        if (!payload) {
          setLoadState({ status: "error" });
          return;
        }
        setLoadState({
          status: "loaded",
          teams: [...payload].sort((left, right) => left.name.localeCompare(right.name)),
        });
      })
      .catch(() => {
        if (active) {
          setLoadState({ status: "error" });
        }
      });
    return () => {
      active = false;
    };
  }, [isAdmin, request]);

  if (!isAdmin) {
    return (
      <Stack spacing={2.5}>
        <Typography component="h1" variant="h2" sx={{ fontWeight: 750, letterSpacing: "-0.035em" }}>
          Access denied
        </Typography>
        <Typography color="text.secondary">
          You need the ADMIN role to manage teams.
        </Typography>
        <MuiLink component={RouterLink} to="/" underline="hover" sx={{ alignSelf: "flex-start", fontWeight: 700 }}>
          Back to home
        </MuiLink>
      </Stack>
    );
  }

  return (
    <Stack spacing={3.5}>
      <Stack spacing={1.5}>
        <MuiLink component={RouterLink} to="/" underline="hover" sx={{ alignSelf: "flex-start", fontWeight: 700 }}>
          Back to home
        </MuiLink>
        <Stack
          direction={{ xs: "column", sm: "row" }}
          spacing={2}
          sx={{ alignItems: { sm: "center" }, justifyContent: "space-between" }}
        >
          <Box>
            <Typography component="h1" variant="h2" sx={{ fontWeight: 750, letterSpacing: "-0.035em" }}>
              Manage teams
            </Typography>
            <Typography color="text.secondary" sx={{ fontSize: "1.08rem", mt: 1.5 }}>
              View and update the teams in the organisation.
            </Typography>
          </Box>
          <Button onClick={openCreateDialog} variant="contained">Create team</Button>
        </Stack>
      </Stack>

      {loadState.status === "loading" && (
        <Box sx={{ display: "grid", minHeight: 200, placeItems: "center" }}>
          <CircularProgress aria-label="Loading teams" />
        </Box>
      )}

      {loadState.status === "error" && (
        <Alert severity="error">We couldn’t load teams. Please try again.</Alert>
      )}

      {loadState.status === "loaded" && loadState.teams.length === 0 && (
        <Paper elevation={0} sx={{ border: "1px solid", borderColor: "divider", p: 4 }}>
          <Typography color="text.secondary">No teams found.</Typography>
        </Paper>
      )}

      {loadState.status === "loaded" && loadState.teams.length > 0 && (
        <TableContainer component={Paper} elevation={0} sx={{ border: "1px solid", borderColor: "divider" }}>
          <Table aria-label="Teams">
            <TableHead>
              <TableRow>
                <TableCell sx={{ fontWeight: 750 }}>Name</TableCell>
                <TableCell sx={{ fontWeight: 750 }}>Colour</TableCell>
                <TableCell align="right" sx={{ fontWeight: 750 }}>Actions</TableCell>
              </TableRow>
            </TableHead>
            <TableBody>
              {loadState.teams.map((team) => (
                <TableRow key={team.id} hover>
                  <TableCell sx={{ fontWeight: 650 }}>{team.name}</TableCell>
                  <TableCell>
                    <Box
                      aria-label={`${team.name} colour: ${team.colour}`}
                      component="span"
                      role="img"
                      sx={{
                        backgroundColor: team.colour,
                        borderColor: "divider",
                        borderRadius: 0.5,
                        borderStyle: "solid",
                        borderWidth: 1,
                        display: "inline-block",
                        height: 20,
                        verticalAlign: "middle",
                        width: 20,
                      }}
                    />
                  </TableCell>
                  <TableCell align="right">
                    <IconButton aria-label={`Edit ${team.name}`} onClick={() => openEditDialog(team)} size="small">
                      <SvgIcon fontSize="small" aria-hidden="true">
                        <path d="M3 17.25V21h3.75L17.81 9.94l-3.75-3.75L3 17.25zm17.71-10.04a1 1 0 0 0 0-1.42l-2.5-2.5a1 1 0 0 0-1.42 0l-1.96 1.96 3.75 3.75 2.13-1.79z" />
                      </SvgIcon>
                    </IconButton>
                  </TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </TableContainer>
      )}

      <Dialog aria-labelledby="team-dialog-title" fullWidth maxWidth="sm" onClose={closeTeamDialog} open={teamDialog !== null}>
        <DialogTitle id="team-dialog-title">
          {teamDialog?.mode === "create" ? "Create team" : "Edit team"}
        </DialogTitle>
        <Box component="form" onSubmit={(event) => void saveTeam(event)}>
          <DialogContent>
            <Stack spacing={2.5} sx={{ pt: 1 }}>
              {saveError && (
                <Alert severity="error">We couldn’t save this team. Please try again.</Alert>
              )}
              <TextField
                autoFocus
                disabled={saving}
                fullWidth
                label="Name"
                onChange={(event) => setDraftName(event.target.value)}
                required
                value={draftName}
              />
              <Stack direction={{ xs: "column", sm: "row" }} spacing={2}>
                <TextField
                  disabled={saving}
                  label="Colour picker"
                  onChange={(event) => updateSelectedColour(event.target.value)}
                  required
                  slotProps={{ htmlInput: { "aria-label": "Colour picker" } }}
                  sx={{ width: { sm: 140 } }}
                  type="color"
                  value={selectedColour}
                />
                <TextField
                  disabled={saving}
                  error={!isDraftColourValid}
                  fullWidth
                  helperText={!isDraftColourValid ? "Enter a colour in #RRGGBB format." : " "}
                  label="Hex colour"
                  onChange={(event) => updateRawColour(event.target.value)}
                  required
                  value={draftColour}
                />
              </Stack>
            </Stack>
          </DialogContent>
          <DialogActions sx={{ px: 3, pb: 2.5 }}>
            <Button disabled={saving} onClick={closeTeamDialog}>Cancel</Button>
            <Button disabled={saving || !isDraftColourValid} type="submit" variant="contained">
              {saving ? "Saving…" : teamDialog?.mode === "create" ? "Create" : "Save changes"}
            </Button>
          </DialogActions>
        </Box>
      </Dialog>
    </Stack>
  );
}

export default TeamsRoute;
