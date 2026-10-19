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

type User = {
  id: string;
  fullName: string;
  email: string;
  managerId: string | null;
  teamId: string | null;
  jobRole: string | null;
  roles: LocalRole[];
};

type EditDraft = {
  fullName: string;
  email: string;
  managerId: string | null;
  jobRole: string;
  roles: LocalRole[];
};

type SortField = "fullName" | "email" | "jobRole";
type SortDirection = "asc" | "desc";
type LoadState =
  | { status: "loading" }
  | { status: "loaded"; users: User[] }
  | { status: "error" };

const columns: { field: SortField; label: string }[] = [
  { field: "fullName", label: "Full name" },
  { field: "email", label: "Email" },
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
      (item.jobRole !== null && typeof item.jobRole !== "string") ||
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
      jobRole: item.jobRole,
      roles: item.roles,
    });
  }
  return decoded;
}

function compareUsers(
  left: User,
  right: User,
  field: SortField,
  direction: SortDirection,
): number {
  const leftValue = left[field] ?? "";
  const rightValue = right[field] ?? "";

  if (field === "jobRole") {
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
  const [sortField, setSortField] = useState<SortField>("fullName");
  const [sortDirection, setSortDirection] = useState<SortDirection>("asc");
  const [editingUser, setEditingUser] = useState<User | null>(null);
  const [editDraft, setEditDraft] = useState<EditDraft | null>(null);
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

  const sortedUsers = useMemo(() => {
    if (loadState.status !== "loaded") {
      return [];
    }
    return [...loadState.users].sort((left, right) => (
      compareUsers(left, right, sortField, sortDirection)
    ));
  }, [loadState, sortDirection, sortField]);

  function changeSort(field: SortField): void {
    if (field === sortField) {
      setSortDirection((current) => current === "asc" ? "desc" : "asc");
      return;
    }
    setSortField(field);
    setSortDirection("asc");
  }

  function openEditDialog(user: User): void {
    setEditingUser(user);
    setEditDraft({
      fullName: user.fullName,
      email: user.email,
      managerId: user.managerId,
      jobRole: user.jobRole ?? "",
      roles: [...user.roles],
    });
    setSaveError(false);
  }

  function closeEditDialog(): void {
    if (saving) {
      return;
    }
    setEditingUser(null);
    setEditDraft(null);
    setSaveError(false);
  }

  function updateDraft(field: keyof Omit<EditDraft, "roles">, value: string): void {
    setEditDraft((current) => current ? { ...current, [field]: value } : current);
  }

  function setAdminRole(enabled: boolean): void {
    setEditDraft((current) => {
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
    if (!editingUser || !editDraft) {
      return;
    }
    setSaving(true);
    setSaveError(false);
    try {
      const result = await request(`/api/users/${editingUser.id}`, {
        method: "PUT",
        headers: {
          Accept: "application/json",
          "Content-Type": "application/json",
        },
        body: JSON.stringify({
          fullName: editDraft.fullName,
          email: editDraft.email,
          managerId: editDraft.managerId,
          teamId: editingUser.teamId,
          jobRole: editDraft.jobRole.trim() || null,
          roles: editDraft.roles,
        }),
      });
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
            users: current.users.map((user) => user.id === updatedUser.id ? updatedUser : user),
          }
        : current);
      setEditingUser(null);
      setEditDraft(null);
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
        <Typography component="h1" variant="h2" sx={{ fontWeight: 750, letterSpacing: "-0.035em" }}>
          Manage users
        </Typography>
        <Typography color="text.secondary" sx={{ fontSize: "1.08rem" }}>
          View the people currently stored in the organisation.
        </Typography>
      </Stack>

      {loadState.status === "loading" && (
        <Box sx={{ display: "grid", minHeight: 200, placeItems: "center" }}>
          <CircularProgress aria-label="Loading users" />
        </Box>
      )}

      {loadState.status === "error" && (
        <Alert severity="error">We couldn’t load users. Please try again.</Alert>
      )}

      {loadState.status === "loaded" && loadState.users.length === 0 && (
        <Paper elevation={0} sx={{ border: "1px solid", borderColor: "divider", p: 4 }}>
          <Typography color="text.secondary">No users found.</Typography>
        </Paper>
      )}

      {loadState.status === "loaded" && loadState.users.length > 0 && (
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
                  <TableCell>{user.jobRole?.trim() ? user.jobRole : "—"}</TableCell>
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

      <Dialog aria-labelledby="edit-user-title" fullWidth maxWidth="sm" onClose={closeEditDialog} open={editingUser !== null}>
        <DialogTitle id="edit-user-title">Edit user</DialogTitle>
        {editDraft && (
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
                  value={editDraft.fullName}
                />
                <TextField
                  disabled
                  fullWidth
                  label="Email"
                  required
                  type="email"
                  value={editDraft.email}
                />
                <ManagerPicker
                  key={editingUser?.id}
                  disabled={saving}
                  editedUserId={editingUser?.id ?? ""}
                  initialManagerId={editDraft.managerId}
                  onManagerIdChange={(managerId) => setEditDraft((current) => (
                    current ? { ...current, managerId } : current
                  ))}
                  request={request}
                />
                <TextField
                  disabled={saving}
                  fullWidth
                  label="Job role"
                  onChange={(event) => updateDraft("jobRole", event.target.value)}
                  value={editDraft.jobRole}
                />
                <FormControl component="fieldset">
                  <FormLabel component="legend">Roles</FormLabel>
                  <FormGroup row>
                    <FormControlLabel control={<Checkbox checked disabled />} label="USER" />
                    <FormControlLabel
                      control={(
                        <Checkbox
                          checked={editDraft.roles.includes("ADMIN")}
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
              <Button disabled={saving} onClick={closeEditDialog}>Cancel</Button>
              <Button disabled={saving} type="submit" variant="contained">
                {saving ? "Saving…" : "Save changes"}
              </Button>
            </DialogActions>
          </Box>
        )}
      </Dialog>
    </Stack>
  );
}

export default UsersRoute;
