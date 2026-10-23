import {
  Alert,
  Box,
  Button,
  CircularProgress,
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
  Typography,
} from "@mui/material";
import { useState, type ReactElement } from "react";
import { Link as RouterLink } from "react-router";

import { useSession } from "../../auth/session-context";
import { TeamDialog } from "./team-dialog";
import { DEFAULT_TEAM_COLOUR, type Team, type TeamInput } from "./model";
import { useTeams } from "./use-teams";

type TeamDialogState =
  | { mode: "create" }
  | { mode: "edit"; team: Team };

const emptyTeam: TeamInput = { name: "", colour: DEFAULT_TEAM_COLOUR };

function BackToHomeLink(): ReactElement {
  return (
    <MuiLink component={RouterLink} to="/" underline="hover" sx={{ alignSelf: "flex-start", fontWeight: 700 }}>
      Back to home
    </MuiLink>
  );
}

function AccessDenied(): ReactElement {
  return (
    <Stack spacing={2.5}>
      <Typography component="h1" variant="h2" sx={{ fontWeight: 750, letterSpacing: "-0.035em" }}>
        Access denied
      </Typography>
      <Typography color="text.secondary">
        You need the ADMIN role to manage teams.
      </Typography>
      <BackToHomeLink />
    </Stack>
  );
}

function AdminTeamsContent(): ReactElement {
  const teams = useTeams();
  const [teamDialog, setTeamDialog] = useState<TeamDialogState | null>(null);
  const initialValue = teamDialog?.mode === "edit"
    ? { name: teamDialog.team.name, colour: teamDialog.team.colour }
    : emptyTeam;

  async function saveTeam(input: TeamInput): Promise<boolean> {
    if (!teamDialog) {
      return false;
    }
    return teamDialog.mode === "create"
      ? teams.create(input)
      : teams.update(teamDialog.team.id, input);
  }

  return (
    <Stack spacing={3.5}>
      <Stack spacing={1.5}>
        <BackToHomeLink />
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
          <Button onClick={() => setTeamDialog({ mode: "create" })} variant="contained">Create team</Button>
        </Stack>
      </Stack>

      {teams.state.status === "loading" && (
        <Box sx={{ display: "grid", minHeight: 200, placeItems: "center" }}>
          <CircularProgress aria-label="Loading teams" />
        </Box>
      )}

      {teams.state.status === "error" && (
        <Alert severity="error">We couldn’t load teams. Please try again.</Alert>
      )}

      {teams.state.status === "loaded" && teams.state.teams.length === 0 && (
        <Paper elevation={0} sx={{ border: "1px solid", borderColor: "divider", p: 4 }}>
          <Typography color="text.secondary">No teams found.</Typography>
        </Paper>
      )}

      {teams.state.status === "loaded" && teams.state.teams.length > 0 && (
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
              {teams.state.teams.map((team) => (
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
                    <IconButton
                      aria-label={`Edit ${team.name}`}
                      onClick={() => setTeamDialog({ mode: "edit", team })}
                      size="small"
                    >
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

      <TeamDialog
        initialValue={initialValue}
        mode={teamDialog?.mode ?? "create"}
        onClose={() => setTeamDialog(null)}
        onSubmit={saveTeam}
        open={teamDialog !== null}
      />
    </Stack>
  );
}

export function TeamsPage(): ReactElement {
  const { session } = useSession();
  const isAdmin = session.authenticated && session.user.roles.includes("ADMIN");

  return isAdmin ? <AdminTeamsContent /> : <AccessDenied />;
}
