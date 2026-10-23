import {
  Alert,
  Box,
  Button,
  CircularProgress,
  Link as MuiLink,
  Paper,
  Stack,
  Typography,
} from "@mui/material";
import { useMemo, useState, type ReactElement } from "react";
import { Link as RouterLink } from "react-router";
import { useSession } from "../../auth/session-context";
import { useTeams } from "../teams/use-teams";
import { useJobRoles } from "../job-roles/use-job-roles";
import type { User } from "./model";
import { useUsers } from "./use-users";
import { UserDialog } from "./user-dialog";
import { UsersTable, type SearchField, type SortDirection, type SortField } from "./users-table";

type DialogState = { mode: "create" } | { mode: "edit"; user: User };

export function UsersPage(): ReactElement {
  const { session } = useSession();
  if (!session.authenticated || !session.user.roles.includes("ADMIN")) {
    return (
      <Stack spacing={2.5}>
        <Typography component="h1" variant="h2" sx={{ fontWeight: 750, letterSpacing: "-0.035em" }}>
          Access denied
        </Typography>
        <Typography color="text.secondary">You need the ADMIN role to manage users.</Typography>
        <MuiLink
          component={RouterLink}
          to="/"
          underline="hover"
          sx={{ alignSelf: "flex-start", fontWeight: 700 }}
        >
          Back to home
        </MuiLink>
      </Stack>
    );
  }
  return <UsersContent />;
}

function UsersContent(): ReactElement {
  const { request } = useSession();
  const { state, create, update } = useUsers();
  const { state: teamsState } = useTeams("api");
  const { state: jobRolesState } = useJobRoles("api");
  const [sortField, setSortField] = useState<SortField>("fullName");
  const [sortDirection, setSortDirection] = useState<SortDirection>("asc");
  const [searchField, setSearchField] = useState<SearchField>("fullName");
  const [searchQuery, setSearchQuery] = useState("");
  const [dialog, setDialog] = useState<DialogState | null>(null);
  const teamNames = useMemo(
    () =>
      new Map(
        teamsState.status === "loaded" ? teamsState.teams.map((team) => [team.id, team.name]) : [],
      ),
    [teamsState],
  );
  const jobRoleNames = useMemo(
    () =>
      new Map(
        jobRolesState.status === "loaded"
          ? jobRolesState.jobRoles.map((role) => [role.id, role.name])
          : [],
      ),
    [jobRolesState],
  );

  function changeSort(field: SortField): void {
    if (field === sortField) {
      setSortDirection((current) => (current === "asc" ? "desc" : "asc"));
    } else {
      setSortField(field);
      setSortDirection("asc");
    }
  }

  return (
    <Stack spacing={3.5}>
      <Stack spacing={1.5}>
        <MuiLink
          component={RouterLink}
          to="/"
          underline="hover"
          sx={{ alignSelf: "flex-start", fontWeight: 700 }}
        >
          Back to home
        </MuiLink>
        <Stack
          direction={{ xs: "column", sm: "row" }}
          spacing={2}
          sx={{ alignItems: { sm: "center" }, justifyContent: "space-between" }}
        >
          <Box>
            <Typography
              component="h1"
              variant="h2"
              sx={{ fontWeight: 750, letterSpacing: "-0.035em" }}
            >
              Manage users
            </Typography>
            <Typography color="text.secondary" sx={{ fontSize: "1.08rem", mt: 1.5 }}>
              View the people currently stored in the organisation.
            </Typography>
          </Box>
          <Button
            disabled={
              state.status !== "loaded" ||
              teamsState.status !== "loaded" ||
              jobRolesState.status !== "loaded"
            }
            onClick={() => setDialog({ mode: "create" })}
            variant="contained"
          >
            Create user
          </Button>
        </Stack>
      </Stack>
      {state.status === "loading" && (
        <Box sx={{ display: "grid", minHeight: 200, placeItems: "center" }}>
          <CircularProgress aria-label="Loading users" />
        </Box>
      )}
      {state.status === "error" && (
        <Alert severity="error">We couldn’t load users. Please try again.</Alert>
      )}
      {teamsState.status === "error" && (
        <Alert severity="error">We couldn’t load teams. Please try again.</Alert>
      )}
      {jobRolesState.status === "error" && (
        <Alert severity="error">We couldn’t load job roles. Please try again.</Alert>
      )}
      {state.status === "loaded" &&
        (state.users.length === 0 ? (
          <Paper elevation={0} sx={{ border: "1px solid", borderColor: "divider", p: 4 }}>
            <Typography color="text.secondary">No users found.</Typography>
          </Paper>
        ) : (
          <UsersTable
            users={state.users}
            teamNames={teamNames}
            jobRoleNames={jobRoleNames}
            sortField={sortField}
            sortDirection={sortDirection}
            searchField={searchField}
            searchQuery={searchQuery}
            onSortChange={changeSort}
            onSearchFieldChange={setSearchField}
            onSearchQueryChange={setSearchQuery}
            onEdit={(user) => setDialog({ mode: "edit", user })}
          />
        ))}
      {dialog && (
        <UserDialog
          key={dialog.mode === "edit" ? dialog.user.id : "create"}
          {...(dialog.mode === "edit"
            ? { mode: "edit", initialUser: dialog.user }
            : { mode: "create" })}
          teamsState={teamsState}
          jobRolesState={jobRolesState}
          request={request}
          onSubmit={(input) =>
            dialog.mode === "create" ? create(input) : update(dialog.user.id, input)
          }
          onClose={() => setDialog(null)}
        />
      )}
    </Stack>
  );
}
