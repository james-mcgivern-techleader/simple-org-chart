import { Alert, Box, Button, CircularProgress, Paper, Stack, Typography } from "@mui/material";
import { useEffect, useMemo, useRef, useState, type ReactElement } from "react";
import { Link as RouterLink, useLocation, useSearchParams } from "react-router";
import { useSession } from "../../auth/session-context";
import { AdminOnly } from "../../components/admin-only";
import { PageHeader } from "../../components/page-header";
import { useTeams } from "../teams/use-teams";
import { useJobRoles } from "../job-roles/use-job-roles";
import { usePositionOptions } from "../positions/position-picker";
import { useAdminPositionOptions } from "../positions/use-positions";
import { useUsers } from "./use-users";
import { getUserDetails } from "./api";
import { UserDeleteDialog } from "./user-delete-dialog";
import { UserDialog } from "./user-dialog";
import type { User, UserPageQuery } from "./model";
import { decodeHealthFilter } from "./health-filter";
import { UsersTable, type SearchField, type SortDirection, type SortField } from "./users-table";

export function UsersPage(): ReactElement {
  return (
    <AdminOnly resourceName="users">
      <UsersContent />
    </AdminOnly>
  );
}

// eslint-disable-next-line max-lines-per-function, complexity -- legacy complexity debt
function UsersContent(): ReactElement {
  const [searchParams, setSearchParams] = useSearchParams();
  const location = useLocation();
  const { request, session } = useSession();
  const { state: teamsState } = useTeams("api");
  const { state: jobRolesState } = useJobRoles("api");
  const positions = usePositionOptions(request);
  const adminPositions = useAdminPositionOptions(request, jobRolesState, teamsState);
  const [page, setPage] = useState(0);
  const [rowsPerPage, setRowsPerPage] = useState<25 | 50 | 100>(25);
  const [sortField, setSortField] = useState<SortField>("fullName");
  const [sortDirection, setSortDirection] = useState<SortDirection>("asc");
  const [searchField, setSearchField] = useState<SearchField>("fullName");
  const [searchQuery, setSearchQuery] = useState("");
  const [createDialogOpen, setCreateDialogOpen] = useState(false);
  const [deleteTarget, setDeleteTarget] = useState<User | null>(null);
  const editUserId = searchParams.get("editUserId");
  const healthFilter = decodeHealthFilter(searchParams.get("healthFilter"));
  const query = useMemo<UserPageQuery>(
    () => ({
      page,
      size: rowsPerPage,
      sortField,
      sortDirection,
      searchField,
      searchQuery,
      healthFilter,
    }),
    [page, rowsPerPage, sortField, sortDirection, searchField, searchQuery, healthFilter],
  );
  const { state, create, update, remove } = useUsers(query);
  const [hydratedEditUser, setHydratedEditUser] = useState<User | null>(null);
  const [failedEditUserId, setFailedEditUserId] = useState<string | null>(null);
  const mounted = useRef(true);
  const currentEditUserId = useRef(editUserId);
  const currentUserId = session.authenticated ? session.user.id : "";
  const pageEditUser =
    state.status === "loaded" && editUserId !== null
      ? (state.page.users.find((user) => user.id === editUserId) ?? null)
      : null;
  const editedUser =
    pageEditUser ?? (hydratedEditUser?.id === editUserId ? hydratedEditUser : null);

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
    if (editUserId === null) return;
    if (state.status !== "loaded" || pageEditUser !== null) return;
    if (hydratedEditUser?.id === editUserId) return;
    const controller = new AbortController();
    void getUserDetails(
      (input, init = {}) => request(input, { ...init, signal: controller.signal }),
      editUserId,
    ).then((result) => {
      if (controller.signal.aborted) return;
      if (result.status === "success") {
        setFailedEditUserId(null);
        setHydratedEditUser(result.user);
        return;
      }
      if (result.status === "not-found") {
        const nextParams = new URLSearchParams(searchParams);
        nextParams.delete("editUserId");
        setSearchParams(nextParams, { replace: true, state: { unavailableUser: true } });
        return;
      }
      setFailedEditUserId(editUserId);
    });
    return () => controller.abort();
  }, [
    editUserId,
    hydratedEditUser,
    pageEditUser,
    request,
    searchParams,
    setSearchParams,
    state.status,
  ]);

  useEffect(() => {
    if (state.status !== "loaded") return;
    const correctedPage =
      state.page.totalPages > 0 && page >= state.page.totalPages
        ? state.page.totalPages - 1
        : state.page.totalPages === 0 && page !== 0
          ? 0
          : null;
    if (correctedPage === null) return;
    let active = true;
    queueMicrotask(() => {
      if (active) setPage(correctedPage);
    });
    return () => {
      active = false;
    };
  }, [page, state]);

  function closeEditDialog(): void {
    setHydratedEditUser(null);
    setFailedEditUserId(null);
    const nextParams = new URLSearchParams(searchParams);
    nextParams.delete("editUserId");
    setSearchParams(nextParams, { replace: true, state: null });
  }

  function openEditDialog(userId: string): void {
    setHydratedEditUser(null);
    setFailedEditUserId(null);
    const nextParams = new URLSearchParams(searchParams);
    nextParams.set("editUserId", userId);
    setSearchParams(nextParams, { replace: true, state: null });
  }

  function clearHealthFilter(): void {
    setPage(0);
    const nextParams = new URLSearchParams(searchParams);
    nextParams.delete("healthFilter");
    setSearchParams(nextParams, { replace: true, state: null });
  }

  function changeSort(field: SortField): void {
    setPage(0);
    if (field === sortField) {
      setSortDirection((current) => (current === "asc" ? "desc" : "asc"));
    } else {
      setSortField(field);
      setSortDirection("asc");
    }
  }

  async function deleteUser(userId: string) {
    const result = await remove(userId);
    if (result === "deleted") {
      positions.reload();
      adminPositions.reload();
      if (mounted.current && currentEditUserId.current === userId) closeEditDialog();
    }
    return result;
  }

  async function createUser(input: Parameters<typeof create>[0]) {
    const status = await create(input);
    if (status === "success") {
      positions.reload();
      adminPositions.reload();
    }
    return status;
  }

  async function updateUser(userId: string, input: Parameters<typeof update>[1]) {
    const status = await update(userId, input);
    if (status === "success") {
      positions.reload();
      adminPositions.reload();
    }
    return status;
  }

  return (
    <Stack spacing={3.5}>
      <PageHeader
        title="Manage users"
        description="View the people currently stored in the organisation."
        primaryAction={
          <Stack direction={{ xs: "column", sm: "row" }} spacing={1.25}>
            <Button component={RouterLink} to="/directory-fields" variant="outlined">
              Manage directory fields
            </Button>
            <Button
              disabled={state.status !== "loaded" || positions.state.status !== "loaded"}
              onClick={() => setCreateDialogOpen(true)}
              variant="contained"
            >
              Create user
            </Button>
          </Stack>
        }
      />
      {state.status === "loading" && (
        <Box sx={{ display: "grid", minHeight: 200, placeItems: "center" }}>
          <CircularProgress aria-label="Loading users" />
        </Box>
      )}
      {state.status === "error" && (
        <Alert severity="error">We couldn’t load users. Please try again.</Alert>
      )}
      {state.status === "loaded" && state.error && (
        <Alert severity="error">We couldn’t load users. Please try again.</Alert>
      )}
      {state.status === "loaded" && state.refreshing && (
        <Box sx={{ display: "grid", minHeight: 48, placeItems: "center" }}>
          <CircularProgress aria-label="Loading users" size={28} />
        </Box>
      )}
      {teamsState.status === "error" && (
        <Alert severity="error">We couldn’t load teams. Please try again.</Alert>
      )}
      {jobRolesState.status === "error" && (
        <Alert severity="error">We couldn’t load job roles. Please try again.</Alert>
      )}
      {(positions.state.status === "error" || adminPositions.state.status === "error") &&
        teamsState.status !== "error" &&
        jobRolesState.status !== "error" && (
          <Alert severity="error">We couldn’t load positions. Please try again.</Alert>
        )}
      {location.state?.unavailableUser === true && (
        <Alert severity="error">User could not be found.</Alert>
      )}
      {editUserId !== null && failedEditUserId === editUserId && (
        <Alert severity="error">We couldn’t load this user. Please try again.</Alert>
      )}
      {state.status === "loaded" && healthFilter !== null && (
        <Paper
          elevation={0}
          role="status"
          sx={{
            alignItems: "center",
            border: "1px solid",
            borderColor: "divider",
            display: "flex",
            gap: 2,
            justifyContent: "space-between",
            px: 2,
            py: 1.25,
          }}
        >
          <Typography sx={{ fontWeight: 700 }}>
            {healthFilter === "without-team" ? "People without teams" : "Incomplete profiles"}
          </Typography>
          <Button onClick={clearHealthFilter} size="small">
            Clear filter
          </Button>
        </Paper>
      )}
      {state.status === "loaded" && (
        <UsersTable
          users={state.page.users}
          positions={adminPositions.state.status === "loaded" ? adminPositions.state.positions : []}
          sortField={sortField}
          sortDirection={sortDirection}
          searchField={searchField}
          searchQuery={searchQuery}
          currentUserId={currentUserId}
          page={page}
          rowsPerPage={rowsPerPage}
          totalElements={state.page.totalElements}
          onSortChange={changeSort}
          onSearchFieldChange={(field) => {
            setPage(0);
            setSearchField(field);
          }}
          onSearchQueryChange={(value) => {
            setPage(0);
            setSearchQuery(value);
          }}
          onPageChange={setPage}
          onRowsPerPageChange={(value) => {
            setPage(0);
            setRowsPerPage(value);
          }}
          onDelete={setDeleteTarget}
          onEdit={(user) => openEditDialog(user.id)}
        />
      )}
      {createDialogOpen && (
        <UserDialog
          key="create"
          mode="create"
          positionsState={positions.state}
          onSubmit={createUser}
          onClose={() => setCreateDialogOpen(false)}
        />
      )}
      {editedUser !== null && positions.state.status !== "loading" && (
        <UserDialog
          key={editedUser.id}
          mode="edit"
          initialUser={editedUser}
          positionsState={positions.state}
          currentUserId={currentUserId}
          onSubmit={(input) => updateUser(editedUser.id, input)}
          onDelete={() => setDeleteTarget(editedUser)}
          onClose={closeEditDialog}
          profileRequest={request}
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
