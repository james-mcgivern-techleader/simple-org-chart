import {
  Alert,
  Box,
  Button,
  Checkbox,
  CircularProgress,
  Dialog,
  DialogActions,
  DialogContent,
  DialogTitle,
  FormControl,
  FormControlLabel,
  FormGroup,
  FormLabel,
  IconButton,
  Link as MuiLink,
  Paper,
  Radio,
  RadioGroup,
  Stack,
  SvgIcon,
  Table,
  TableBody,
  TableCell,
  TableContainer,
  TableHead,
  TableRow,
  TableSortLabel,
  TextField,
  Typography,
} from "@mui/material";
import { useEffect, useMemo, useState, type FormEvent, type ReactElement } from "react";
import { Link as RouterLink } from "react-router";

import { useSession } from "../auth/session-context";
import type { LocalRole } from "../auth/session";
import { ManagerPicker } from "./manager-picker";
import {
  JobRolePicker,
  type JobRoleOption,
  type JobRoleOptionsState,
} from "./job-role-picker";
import { TeamPicker, type TeamOption, type TeamOptionsState } from "./team-picker";

type User = {
  id: string;
  fullName: string;
  email: string;
  managerId: string | null;
  teamId: string | null;
  jobRoleId: string | null;
  roles: LocalRole[];
};

type UserDraft = {
  fullName: string;
  email: string;
  managerId: string | null;
  teamId: string | null;
  jobRoleId: string | null;
  roles: LocalRole[];
};

type SortField = "fullName" | "email" | "team" | "jobRole";
type SearchField = SortField;
type SortDirection = "asc" | "desc";
type LoadState =
  | { status: "loading" }
  | { status: "loaded"; users: User[] }
  | { status: "error" };

type UserDialogState =
  | { mode: "create" }
  | { mode: "edit"; user: User };

const columns: { field: SortField; label: string }[] = [
  { field: "fullName", label: "Full name" },
  { field: "email", label: "Email" },
  { field: "team", label: "Team" },
  { field: "jobRole", label: "Job role" },
];

const collator = new Intl.Collator(undefined, {
  numeric: true,
  sensitivity: "base",
});

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null;
}

function decodeUsers(value: unknown): User[] | null {
  if (!Array.isArray(value)) {
    return null;
  }

  const decoded: User[] = [];
  for (const item of value) {
    if (
      !isRecord(item) ||
      typeof item.id !== "string" ||
      typeof item.fullName !== "string" ||
      typeof item.email !== "string" ||
      (item.managerId !== null && typeof item.managerId !== "string") ||
      (item.teamId !== null && typeof item.teamId !== "string") ||
      (item.jobRoleId !== null && typeof item.jobRoleId !== "string") ||
      !Array.isArray(item.roles) ||
      item.roles.length === 0 ||
      !item.roles.every((role) => role === "USER" || role === "ADMIN")
    ) {
      return null;
    }
    decoded.push({
      id: item.id,
      fullName: item.fullName,
      email: item.email,
      managerId: item.managerId,
      teamId: item.teamId,
      jobRoleId: item.jobRoleId,
      roles: item.roles,
    });
  }
  return decoded;
}

function decodeTeams(value: unknown): TeamOption[] | null {
  if (!Array.isArray(value)) {
    return null;
  }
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
  if (!Array.isArray(value)) {
    return null;
  }
  const jobRoles: JobRoleOption[] = [];
  for (const item of value) {
    if (!isRecord(item) || typeof item.id !== "string" || typeof item.name !== "string") {
      return null;
    }
    jobRoles.push({ id: item.id, name: item.name });
  }
  return jobRoles;
}

function compareUsers(
  left: User,
  right: User,
  field: SortField,
  direction: SortDirection,
  teamNames: ReadonlyMap<string, string>,
  jobRoleNames: ReadonlyMap<string, string>,
): number {
  const valueFor = (user: User): string => {
    if (field === "team") return teamNames.get(user.teamId ?? "") ?? "";
    if (field === "jobRole") return jobRoleNames.get(user.jobRoleId ?? "") ?? "";
    return user[field];
  };
  const leftValue = valueFor(left);
  const rightValue = valueFor(right);

  if (field === "jobRole" || field === "team") {
    const leftMissing = leftValue.trim().length === 0;
    const rightMissing = rightValue.trim().length === 0;
    if (leftMissing !== rightMissing) {
      return leftMissing ? 1 : -1;
    }
  }

  const comparison = collator.compare(leftValue, rightValue);
  if (comparison !== 0) {
    return direction === "asc" ? comparison : -comparison;
  }
  return collator.compare(left.fullName, right.fullName);
}

export function UsersRoute(): ReactElement {
  const { request, session } = useSession();
  const isAdmin = session.authenticated && session.user.roles.includes("ADMIN");
  const [loadState, setLoadState] = useState<LoadState>({ status: "loading" });
  const [teamsState, setTeamsState] = useState<TeamOptionsState>({ status: "loading" });
  const [jobRolesState, setJobRolesState] = useState<JobRoleOptionsState>({ status: "loading" });
  const [sortField, setSortField] = useState<SortField>("fullName");
  const [sortDirection, setSortDirection] = useState<SortDirection>("asc");
  const [searchQuery, setSearchQuery] = useState("");
  const [searchField, setSearchField] = useState<SearchField>("fullName");
  const [userDialog, setUserDialog] = useState<UserDialogState | null>(null);
  const [userDraft, setUserDraft] = useState<UserDraft | null>(null);
  const [saveError, setSaveError] = useState(false);
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    let active = true;

    async function loadUsers(): Promise<void> {
      if (!isAdmin) {
        return;
      }
      try {
        const result = await request("/api/users");
        if (!active || result.kind === "anonymous") {
          return;
        }
        if (result.kind === "access-denied") {
          setLoadState({ status: "error" });
          return;
        }
        if (!result.response.ok) {
          setLoadState({ status: "error" });
          return;
        }
        const users = decodeUsers(await result.response.json());
        setLoadState(users ? { status: "loaded", users } : { status: "error" });
      } catch {
        if (active) {
          setLoadState({ status: "error" });
        }
      }
    }

    void loadUsers();
    return () => {
      active = false;
    };
  }, [isAdmin, request]);

  useEffect(() => {
    let active = true;

    async function loadJobRoles(): Promise<void> {
      if (!isAdmin) {
        return;
      }
      try {
        const result = await request("/api/job-roles");
        if (!active || result.kind === "anonymous") {
          return;
        }
        if (result.kind !== "success" || !result.response.ok) {
          setJobRolesState({ status: "error" });
          return;
        }
        const jobRoles = decodeJobRoles(await result.response.json());
        setJobRolesState(jobRoles ? { status: "loaded", jobRoles } : { status: "error" });
      } catch {
        if (active) {
          setJobRolesState({ status: "error" });
        }
      }
    }

    void loadJobRoles();
    return () => {
      active = false;
    };
  }, [isAdmin, request]);

  useEffect(() => {
    let active = true;

    async function loadTeams(): Promise<void> {
      if (!isAdmin) {
        return;
      }
      try {
        const result = await request("/api/teams");
        if (!active || result.kind === "anonymous") {
          return;
        }
        if (result.kind !== "success" || !result.response.ok) {
          setTeamsState({ status: "error" });
          return;
        }
        const teams = decodeTeams(await result.response.json());
        setTeamsState(teams ? { status: "loaded", teams } : { status: "error" });
      } catch {
        if (active) {
          setTeamsState({ status: "error" });
        }
      }
    }

    void loadTeams();
    return () => {
      active = false;
    };
  }, [isAdmin, request]);

  const teamNames = useMemo(() => new Map(
    teamsState.status === "loaded" ? teamsState.teams.map((team) => [team.id, team.name]) : [],
  ), [teamsState]);
  const jobRoleNames = useMemo(() => new Map(
    jobRolesState.status === "loaded"
      ? jobRolesState.jobRoles.map((jobRole) => [jobRole.id, jobRole.name])
      : [],
  ), [jobRolesState]);

  const sortedUsers = useMemo(() => {
    if (loadState.status !== "loaded") {
      return [];
    }
    const normalizedQuery = searchQuery.toLocaleLowerCase();
    return loadState.users.filter((user) => {
      const value = searchField === "team"
        ? teamNames.get(user.teamId ?? "") ?? ""
        : searchField === "jobRole"
          ? jobRoleNames.get(user.jobRoleId ?? "") ?? ""
          : user[searchField];
      return value.toLocaleLowerCase().includes(normalizedQuery);
    }).sort((left, right) => (
      compareUsers(left, right, sortField, sortDirection, teamNames, jobRoleNames)
    ));
  }, [jobRoleNames, loadState, searchField, searchQuery, sortDirection, sortField, teamNames]);

  function changeSort(field: SortField): void {
    if (field === sortField) {
      setSortDirection((current) => current === "asc" ? "desc" : "asc");
      return;
    }
    setSortField(field);
    setSortDirection("asc");
  }

  function openCreateDialog(): void {
    setUserDialog({ mode: "create" });
    setUserDraft({
      fullName: "",
      email: "",
      managerId: null,
      teamId: null,
      jobRoleId: null,
      roles: ["USER"],
    });
    setSaveError(false);
  }

  function openEditDialog(user: User): void {
    setUserDialog({ mode: "edit", user });
    setUserDraft({
      fullName: user.fullName,
      email: user.email,
      managerId: user.managerId,
      teamId: user.teamId,
      jobRoleId: user.jobRoleId,
      roles: [...user.roles],
    });
    setSaveError(false);
  }

  function closeUserDialog(): void {
    if (saving) {
      return;
    }
    setUserDialog(null);
    setUserDraft(null);
    setSaveError(false);
  }

  function updateDraft(field: keyof Omit<UserDraft, "roles">, value: string): void {
    setUserDraft((current) => current ? { ...current, [field]: value } : current);
  }

  function setAdminRole(enabled: boolean): void {
    setUserDraft((current) => {
      if (!current) {
        return current;
      }
      return {
        ...current,
        roles: enabled ? ["USER", "ADMIN"] : ["USER"],
      };
    });
  }

  async function saveUser(event: FormEvent<HTMLFormElement>): Promise<void> {
    event.preventDefault();
    if (!userDialog || !userDraft) {
      return;
    }
    setSaving(true);
    setSaveError(false);
    try {
      const isCreating = userDialog.mode === "create";
      const result = await request(
        isCreating ? "/api/users" : `/api/users/${userDialog.user.id}`,
        {
          method: isCreating ? "POST" : "PUT",
          headers: {
            Accept: "application/json",
            "Content-Type": "application/json",
          },
          body: JSON.stringify({
            fullName: userDraft.fullName,
            email: userDraft.email,
            managerId: userDraft.managerId,
            teamId: userDraft.teamId,
            jobRoleId: userDraft.jobRoleId,
            roles: userDraft.roles,
          }),
        },
      );
      if (result.kind !== "success" || !result.response.ok) {
        setSaveError(true);
        return;
      }
      const decoded = decodeUsers([await result.response.json()]);
      if (!decoded) {
        setSaveError(true);
        return;
      }
      const updatedUser = decoded[0];
      setLoadState((current) => current.status === "loaded"
        ? {
            status: "loaded",
            users: isCreating
              ? [...current.users, updatedUser]
              : current.users.map((user) => user.id === updatedUser.id ? updatedUser : user),
          }
        : current);
      setUserDialog(null);
      setUserDraft(null);
    } catch {
      setSaveError(true);
    } finally {
      setSaving(false);
    }
  }

  if (!isAdmin) {
    return (
      <Stack spacing={2.5}>
        <Typography component="h1" variant="h2" sx={{ fontWeight: 750, letterSpacing: "-0.035em" }}>
          Access denied
        </Typography>
        <Typography color="text.secondary">
          You need the ADMIN role to manage users.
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
            <Typography component="h1" variant="h2" sx={{ fontWeight: 750, letterSpacing: "-0.035em" }}>
              Manage users
            </Typography>
            <Typography color="text.secondary" sx={{ fontSize: "1.08rem", mt: 1.5 }}>
              View the people currently stored in the organisation.
            </Typography>
          </Box>
          <Button
            disabled={
              loadState.status !== "loaded"
              || teamsState.status !== "loaded"
              || jobRolesState.status !== "loaded"
            }
            onClick={openCreateDialog}
            variant="contained"
          >
            Create user
          </Button>
        </Stack>
      </Stack>

      {loadState.status === "loading" && (
        <Box sx={{ display: "grid", minHeight: 200, placeItems: "center" }}>
          <CircularProgress aria-label="Loading users" />
        </Box>
      )}

      {loadState.status === "error" && (
        <Alert severity="error">We couldn’t load users. Please try again.</Alert>
      )}

      {teamsState.status === "error" && (
        <Alert severity="error">We couldn’t load teams. Please try again.</Alert>
      )}

      {jobRolesState.status === "error" && (
        <Alert severity="error">We couldn’t load job roles. Please try again.</Alert>
      )}

      {loadState.status === "loaded" && loadState.users.length === 0 && (
        <Paper elevation={0} sx={{ border: "1px solid", borderColor: "divider", p: 4 }}>
          <Typography color="text.secondary">No users found.</Typography>
        </Paper>
      )}

      {loadState.status === "loaded" && loadState.users.length > 0 && (
        <Stack spacing={2}>
          <TextField
            fullWidth
            label="Search users"
            onChange={(event) => setSearchQuery(event.target.value)}
            type="search"
            value={searchQuery}
          />
          <FormControl component="fieldset">
            <FormLabel component="legend">Search by</FormLabel>
            <RadioGroup
              onChange={(event) => setSearchField(event.target.value as SearchField)}
              row
              value={searchField}
            >
              {columns.map(({ field, label }) => (
                <FormControlLabel
                  control={<Radio />}
                  key={field}
                  label={label}
                  value={field}
                />
              ))}
            </RadioGroup>
          </FormControl>
          {sortedUsers.length === 0 ? (
            <Paper elevation={0} sx={{ border: "1px solid", borderColor: "divider", p: 4 }}>
              <Typography color="text.secondary">No users match your search.</Typography>
            </Paper>
          ) : (
            <TableContainer component={Paper} elevation={0} sx={{ border: "1px solid", borderColor: "divider" }}>
              <Table aria-label="Users">
                <TableHead>
                  <TableRow>
                    {columns.map(({ field, label }) => (
                      <TableCell
                        key={field}
                        sortDirection={sortField === field ? sortDirection : false}
                        sx={{ fontWeight: 750, whiteSpace: "nowrap" }}
                      >
                        <TableSortLabel
                          active={sortField === field}
                          direction={sortField === field ? sortDirection : "asc"}
                          onClick={() => changeSort(field)}
                        >
                          {label}
                        </TableSortLabel>
                      </TableCell>
                    ))}
                    <TableCell align="right" sx={{ fontWeight: 750 }}>Actions</TableCell>
                  </TableRow>
                </TableHead>
                <TableBody>
                  {sortedUsers.map((user) => (
                    <TableRow key={user.id} hover>
                      <TableCell sx={{ fontWeight: 650 }}>{user.fullName}</TableCell>
                      <TableCell>{user.email}</TableCell>
                      <TableCell>{user.teamId === null ? "—" : teamNames.get(user.teamId) ?? "Unknown team"}</TableCell>
                      <TableCell>
                        {user.jobRoleId === null
                          ? "—"
                          : jobRoleNames.get(user.jobRoleId) ?? "Unknown job role"}
                      </TableCell>
                      <TableCell align="right">
                        <IconButton aria-label={`Edit ${user.fullName}`} onClick={() => openEditDialog(user)} size="small">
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
        </Stack>
      )}

      <Dialog aria-labelledby="user-dialog-title" fullWidth maxWidth="sm" onClose={closeUserDialog} open={userDialog !== null}>
        <DialogTitle id="user-dialog-title">
          {userDialog?.mode === "create" ? "Create user" : "Edit user"}
        </DialogTitle>
        {userDraft && (
          <Box component="form" onSubmit={(event) => void saveUser(event)}>
            <DialogContent>
              <Stack spacing={2.5} sx={{ pt: 1 }}>
                {saveError && (
                  <Alert severity="error">We couldn’t save this user. Please try again.</Alert>
                )}
                <TextField
                  autoFocus
                  disabled={saving}
                  fullWidth
                  label="Name"
                  onChange={(event) => updateDraft("fullName", event.target.value)}
                  required
                  value={userDraft.fullName}
                />
                <TextField
                  disabled={saving || userDialog?.mode === "edit"}
                  fullWidth
                  label="Email"
                  onChange={userDialog?.mode === "create"
                    ? (event) => updateDraft("email", event.target.value)
                    : undefined}
                  required
                  type="email"
                  value={userDraft.email}
                />
                <ManagerPicker
                  key={userDialog?.mode === "edit" ? userDialog.user.id : "create"}
                  disabled={saving}
                  editedUserId={userDialog?.mode === "edit" ? userDialog.user.id : ""}
                  initialManagerId={userDraft.managerId}
                  jobRoleNames={jobRoleNames}
                  onManagerIdChange={(managerId) => setUserDraft((current) => (
                    current ? { ...current, managerId } : current
                  ))}
                  request={request}
                />
                <TeamPicker
                  disabled={saving}
                  onTeamIdChange={(teamId) => setUserDraft((current) => (
                    current ? { ...current, teamId } : current
                  ))}
                  teamId={userDraft.teamId}
                  teamsState={teamsState}
                />
                <JobRolePicker
                  disabled={saving}
                  jobRoleId={userDraft.jobRoleId}
                  jobRolesState={jobRolesState}
                  onJobRoleIdChange={(jobRoleId) => setUserDraft((current) => (
                    current ? { ...current, jobRoleId } : current
                  ))}
                />
                <FormControl component="fieldset">
                  <FormLabel component="legend">Roles</FormLabel>
                  <FormGroup row>
                    <FormControlLabel control={<Checkbox checked disabled />} label="USER" />
                    <FormControlLabel
                      control={(
                        <Checkbox
                          checked={userDraft.roles.includes("ADMIN")}
                          disabled={saving}
                          onChange={(event) => setAdminRole(event.target.checked)}
                        />
                      )}
                      label="ADMIN"
                    />
                  </FormGroup>
                </FormControl>
              </Stack>
            </DialogContent>
            <DialogActions sx={{ px: 3, pb: 2.5 }}>
              <Button disabled={saving} onClick={closeUserDialog}>Cancel</Button>
              <Button
                disabled={
                  saving
                  || teamsState.status !== "loaded"
                  || jobRolesState.status !== "loaded"
                  || (userDraft.teamId !== null && !teamNames.has(userDraft.teamId))
                  || (userDraft.jobRoleId !== null && !jobRoleNames.has(userDraft.jobRoleId))
                }
                type="submit"
                variant="contained"
              >
                {saving ? "Saving…" : userDialog?.mode === "create" ? "Create" : "Save changes"}
              </Button>
            </DialogActions>
          </Box>
        )}
      </Dialog>
    </Stack>
  );
}

export default UsersRoute;
