import {
  Alert,
  Box,
  Button,
  CircularProgress,
  IconButton,
  Paper,
  Stack,
  SvgIcon,
  Table,
  TableBody,
  TableCell,
  TableContainer,
  TableHead,
  TableRow,
  Tooltip,
  Typography,
} from "@mui/material";
import { useState, type ReactElement } from "react";

import { AdminOnly } from "../../components/admin-only";
import { PageHeader } from "../../components/page-header";
import { TeamDeleteDialog, TeamDialog } from "./team-dialog";
import { DEFAULT_TEAM_COLOUR, type Team, type TeamInput, type TeamListItem } from "./model";
import { useTeams } from "./use-teams";

type TeamDialogState = { mode: "create" } | { mode: "edit"; team: Team };

const emptyTeam: TeamInput = { name: "", colour: DEFAULT_TEAM_COLOUR };

function AdminTeamsContent(): ReactElement {
  const teams = useTeams();
  const [teamDialog, setTeamDialog] = useState<TeamDialogState | null>(null);
  const [deleteTarget, setDeleteTarget] = useState<TeamListItem | null>(null);
  const initialValue =
    teamDialog?.mode === "edit"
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
      <PageHeader
        title="Manage teams"
        description="View and update the teams in the organisation."
        primaryAction={
          <Button onClick={() => setTeamDialog({ mode: "create" })} variant="contained">
            Create team
          </Button>
        }
      />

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
        <TableContainer
          component={Paper}
          elevation={0}
          sx={{ border: "1px solid", borderColor: "divider" }}
        >
          <Table aria-label="Teams">
            <TableHead>
              <TableRow>
                <TableCell sx={{ fontWeight: 750 }}>Name</TableCell>
                <TableCell sx={{ fontWeight: 750 }}>Colour</TableCell>
                <TableCell align="right" sx={{ fontWeight: 750 }}>
                  Actions
                </TableCell>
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
                    <Tooltip
                      describeChild
                      title={
                        team.teamSize > 0
                          ? `This team has ${team.teamSize} ${team.teamSize === 1 ? "member" : "members"}. Reassign them before deleting the team.`
                          : ""
                      }
                    >
                      <span
                        aria-label={
                          team.teamSize > 0 ? `Why ${team.name} cannot be deleted` : undefined
                        }
                        style={{ display: "inline-flex" }}
                        tabIndex={team.teamSize > 0 ? 0 : undefined}
                      >
                        <IconButton
                          aria-label={`Delete ${team.name}`}
                          disabled={team.teamSize > 0}
                          onClick={() => {
                            setTeamDialog(null);
                            setDeleteTarget(team);
                          }}
                          size="small"
                        >
                          <SvgIcon fontSize="small" aria-hidden="true">
                            <path d="M6 19c0 1.1.9 2 2 2h8c1.1 0 2-.9 2-2V7H6v12zM8 9h8v10H8V9zm7.5-5-1-1h-5l-1 1H5v2h14V4z" />
                          </SvgIcon>
                        </IconButton>
                      </span>
                    </Tooltip>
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
      <TeamDeleteDialog
        team={deleteTarget}
        onClose={() => setDeleteTarget(null)}
        onDelete={teams.remove}
      />
    </Stack>
  );
}

export function TeamsPage(): ReactElement {
  return (
    <AdminOnly resourceName="teams">
      <AdminTeamsContent />
    </AdminOnly>
  );
}
