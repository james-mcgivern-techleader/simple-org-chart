import {
  Alert,
  Box,
  Button,
  CircularProgress,
  Paper,
  Stack,
  Typography,
} from "@mui/material";
import { useEffect, useMemo, useRef, useState, type ReactElement } from "react";
import { useLocation, useSearchParams } from "react-router";
import { Link } from "react-router";
import { useSession } from "../../auth/session-context";
import { AdminOnly } from "../../components/admin-only";
import { PageHeader } from "../../components/page-header";
import { useTeams } from "../teams/use-teams";
import { useJobRoles } from "../job-roles/use-job-roles";
import { useUsers } from "./use-users";
import { UserDeleteDialog } from "./user-delete-dialog";
import { UserDialog } from "./user-dialog";
import type { User } from "./model";
import { applyHealthFilter, decodeHealthFilter } from "./health-filter";
import { UsersTable, type SearchField, type SortDirection, type SortField } from "./users-table";

export function UsersPage(): ReactElement {
  return (
    <AdminOnly resourceName="users">
      <UsersContent />
    </AdminOnly>
  );
}

function UsersContent(): ReactElement {
  const [searchParams, setSearchParams] = useSearchParams();
  const location = useLocation();
  const { request, session } = useSession();
  const { state, create, update, remove } = useUsers();
  const { state: teamsState } = useTeams("api");
  const { state: jobRolesState } = useJobRoles("api");
  const [sortField, setSortField] = useState<SortField>("fullName");
  const [sortDirection, setSortDirection] = useState<SortDirection>("asc");
  const [searchField, setSearchField] = useState<SearchField>("fullName");
  const [searchQuery, setSearchQuery] = useState("");
  const [createDialogOpen, setCreateDialogOpen] = useState(false);
  const [deleteTarget, setDeleteTarget] = useState<User | null>(null);
  const editUserId = searchParams.get("editUserId");
  const healthFilter = decodeHealthFilter(searchParams.get("healthFilter"));
  const mounted = useRef(true);
  const currentEditUserId = useRef(editUserId);
  const currentUserId = session.authenticated ? session.user.id : "";
  const editedUser = useMemo(
    () => state.status === "loaded" && editUserId !== null
      ? state.users.find((user) => user.id === editUserId) ?? null
      : null,
    [editUserId, state],
  );
  const filteredUsers = useMemo(
    () => state.status === "loaded" ? applyHealthFilter(state.users, healthFilter) : [],
    [healthFilter, state],
  );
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

  useEffect(() => {
    mounted.current = true;
    return () => {
      mounted.current = false;
    };
  }, []);

  useEffect(() => {
    currentEditUserId.current = editUserId;
  }, [editUserId]);

  useEffect(() => {
    if (editUserId === null || state.status !== "loaded") return;
    if (editedUser !== null) return;
    const nextParams = new URLSearchParams(searchParams);
    nextParams.delete("editUserId");
    setSearchParams(nextParams, { replace: true, state: { unavailableUser: true } });
  }, [editUserId, editedUser, searchParams, setSearchParams, state.status]);

  function closeEditDialog(): void {
    const nextParams = new URLSearchParams(searchParams);
    nextParams.delete("editUserId");
    setSearchParams(nextParams, { replace: true, state: null });
  }

  function openEditDialog(userId: string): void {
    const nextParams = new URLSearchParams(searchParams);
    nextParams.set("editUserId", userId);
    setSearchParams(nextParams, { replace: true, state: null });
  }

  function clearHealthFilter(): void {
    const nextParams = new URLSearchParams(searchParams);
    nextParams.delete("healthFilter");
    setSearchParams(nextParams, { replace: true, state: null });
  }

  function changeSort(field: SortField): void {
    if (field === sortField) {
      setSortDirection((current) => (current === "asc" ? "desc" : "asc"));
    } else {
      setSortField(field);
      setSortDirection("asc");
    }
  }

  async function deleteUser(userId: string) {
    const result = await remove(userId);
    if (result === "deleted" && mounted.current && currentEditUserId.current === userId) {
      closeEditDialog();
    }
    return result;
  }

  return (
    <Stack spacing={3.5}>
      <PageHeader
        title="Manage users"
        description="View the people currently stored in the organisation."
        primaryAction={<Stack direction={{ xs: "column", sm: "row" }} spacing={1.5}
          sx={{ flexWrap: "wrap" }}>
          <Button component={Link} to="/users/import" variant="outlined">Import CSV</Button>
          <Button
              disabled={
                state.status !== "loaded" ||
                teamsState.status !== "loaded" ||
                jobRolesState.status !== "loaded"
              }
              onClick={() => setCreateDialogOpen(true)}
              variant="contained"
            >
              Create user
            </Button>
        </Stack>}
      />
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
      {location.state?.unavailableUser === true && (
        <Alert severity="error">User could not be found.</Alert>
      )}
      {state.status === "loaded" && healthFilter !== null && (
        <Paper
          elevation={0}
          role="status"
          sx={{ alignItems: "center", border: "1px solid", borderColor: "divider", display: "flex",
            gap: 2, justifyContent: "space-between", px: 2, py: 1.25 }}
        >
          <Typography sx={{ fontWeight: 700 }}>
            {healthFilter === "without-team" ? "People without teams" : "Incomplete profiles"}
          </Typography>
          <Button onClick={clearHealthFilter} size="small">Clear filter</Button>
        </Paper>
      )}
      {state.status === "loaded" &&
        (state.users.length === 0 ? (
          <Paper elevation={0} sx={{ border: "1px solid", borderColor: "divider", p: 4 }}>
            <Typography color="text.secondary">No users found.</Typography>
          </Paper>
        ) : (
          <UsersTable
            users={filteredUsers}
            teamNames={teamNames}
            jobRoleNames={jobRoleNames}
            sortField={sortField}
            sortDirection={sortDirection}
            searchField={searchField}
            searchQuery={searchQuery}
            currentUserId={currentUserId}
            onSortChange={changeSort}
            onSearchFieldChange={setSearchField}
            onSearchQueryChange={setSearchQuery}
            onDelete={setDeleteTarget}
            onEdit={(user) => openEditDialog(user.id)}
          />
        ))}
      {createDialogOpen && (
        <UserDialog
          key="create"
          mode="create"
          teamsState={teamsState}
          jobRolesState={jobRolesState}
          request={request}
          onSubmit={create}
          onClose={() => setCreateDialogOpen(false)}
        />
      )}
      {editedUser !== null && teamsState.status !== "loading" && jobRolesState.status !== "loading" && (
        <UserDialog
          key={editedUser.id}
          mode="edit"
          initialUser={editedUser}
          teamsState={teamsState}
          jobRolesState={jobRolesState}
          request={request}
          currentUserId={currentUserId}
          onSubmit={(input) => update(editedUser.id, input)}
          onDelete={() => setDeleteTarget(editedUser)}
          onClose={closeEditDialog}
        />
      )}
      <UserDeleteDialog
        user={deleteTarget}
        onClose={() => setDeleteTarget(null)}
        onDelete={deleteUser}
      />
    </Stack>
  );
}
