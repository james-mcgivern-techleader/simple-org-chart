import {
  Alert,
  Box,
  Button,
  CircularProgress,
  Dialog,
  DialogActions,
  DialogContent,
  DialogContentText,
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

type JobRole = {
  id: string;
  name: string;
};

type LoadState =
  | { status: "loading" }
  | { status: "loaded"; jobRoles: JobRole[] }
  | { status: "error" };

type JobRoleDialogState =
  | { mode: "create" }
  | { mode: "edit"; jobRole: JobRole };

type DeleteError = "in-use" | "generic" | null;

function decodeJobRoles(value: unknown): JobRole[] | null {
  if (!Array.isArray(value)) return null;
  const jobRoles: JobRole[] = [];
  for (const item of value) {
    if (
      typeof item !== "object"
      || item === null
      || typeof (item as Record<string, unknown>).id !== "string"
      || typeof (item as Record<string, unknown>).name !== "string"
    ) {
      return null;
    }
    jobRoles.push({
      id: (item as Record<string, unknown>).id as string,
      name: (item as Record<string, unknown>).name as string,
    });
  }
  return jobRoles;
}

function sortByName(jobRoles: JobRole[]): JobRole[] {
  return [...jobRoles].sort((left, right) => left.name.localeCompare(right.name));
}

async function hasErrorCode(response: Response, code: string): Promise<boolean> {
  try {
    const body = await response.json() as unknown;
    return typeof body === "object" && body !== null
      && (body as Record<string, unknown>).code === code;
  } catch {
    return false;
  }
}

export function JobRolesRoute(): ReactElement {
  const { request, session } = useSession();
  const isAdmin = session.authenticated && session.user.roles.includes("ADMIN");
  const [loadState, setLoadState] = useState<LoadState>({ status: "loading" });
  const [jobRoleDialog, setJobRoleDialog] = useState<JobRoleDialogState | null>(null);
  const [draftName, setDraftName] = useState("");
  const [saving, setSaving] = useState(false);
  const [saveError, setSaveError] = useState(false);
  const [deleteTarget, setDeleteTarget] = useState<JobRole | null>(null);
  const [deleting, setDeleting] = useState(false);
  const [deleteError, setDeleteError] = useState<DeleteError>(null);
  const canSave = draftName.trim().length > 0;

  function openCreateDialog(): void {
    setJobRoleDialog({ mode: "create" });
    setDraftName("");
    setSaveError(false);
  }

  function openEditDialog(jobRole: JobRole): void {
    setJobRoleDialog({ mode: "edit", jobRole });
    setDraftName(jobRole.name);
    setSaveError(false);
  }

  function closeJobRoleDialog(): void {
    if (saving) return;
    setJobRoleDialog(null);
    setDraftName("");
    setSaveError(false);
  }

  function openDeleteDialog(jobRole: JobRole): void {
    setJobRoleDialog(null);
    setDeleteTarget(jobRole);
    setDeleteError(null);
  }

  function closeDeleteDialog(): void {
    if (deleting) return;
    setDeleteTarget(null);
    setDeleteError(null);
  }

  async function saveJobRole(event: FormEvent<HTMLFormElement>): Promise<void> {
    event.preventDefault();
    if (!jobRoleDialog || !canSave) return;
    setSaving(true);
    setSaveError(false);
    try {
      const isCreating = jobRoleDialog.mode === "create";
      const result = await request(
        isCreating ? "/api/job-roles" : `/api/job-roles/${jobRoleDialog.jobRole.id}`,
        {
          method: isCreating ? "POST" : "PUT",
          headers: { Accept: "application/json", "Content-Type": "application/json" },
          body: JSON.stringify({ name: draftName }),
        },
      );
      if (result.kind !== "success" || !result.response.ok) {
        setSaveError(true);
        return;
      }
      const decoded = decodeJobRoles([await result.response.json()]);
      if (!decoded) {
        setSaveError(true);
        return;
      }
      const updated = decoded[0];
      setLoadState((current) => current.status === "loaded"
        ? {
            status: "loaded",
            jobRoles: sortByName(isCreating
              ? [...current.jobRoles, updated]
              : current.jobRoles.map((jobRole) => jobRole.id === updated.id ? updated : jobRole)),
          }
        : current);
      setJobRoleDialog(null);
      setDraftName("");
    } catch {
      setSaveError(true);
    } finally {
      setSaving(false);
    }
  }

  async function deleteJobRole(): Promise<void> {
    if (!deleteTarget) return;
    setDeleting(true);
    setDeleteError(null);
    try {
      const result = await request(`/api/job-roles/${deleteTarget.id}`, { method: "DELETE" });
      if (result.kind !== "success") {
        setDeleteError("generic");
        return;
      }
      if (!result.response.ok) {
        setDeleteError(result.response.status === 409
          && await hasErrorCode(result.response, "JOB_ROLE_IN_USE") ? "in-use" : "generic");
        return;
      }
      setLoadState((current) => current.status === "loaded"
        ? { status: "loaded", jobRoles: current.jobRoles.filter((jobRole) => jobRole.id !== deleteTarget.id) }
        : current);
      setDeleteTarget(null);
    } catch {
      setDeleteError("generic");
    } finally {
      setDeleting(false);
    }
  }

  useEffect(() => {
    let active = true;
    if (!isAdmin) return () => { active = false; };
    void request("/api/job-roles")
      .then(async (result) => {
        if (!active) return;
        if (result.kind !== "success" || !result.response.ok) {
          setLoadState({ status: "error" });
          return;
        }
        const payload = decodeJobRoles(await result.response.json());
        setLoadState(payload
          ? { status: "loaded", jobRoles: sortByName(payload) }
          : { status: "error" });
      })
      .catch(() => { if (active) setLoadState({ status: "error" }); });
    return () => { active = false; };
  }, [isAdmin, request]);

  if (!isAdmin) {
    return (
      <Stack spacing={2.5}>
        <Typography component="h1" variant="h2" sx={{ fontWeight: 750, letterSpacing: "-0.035em" }}>
          Access denied
        </Typography>
        <Typography color="text.secondary">You need the ADMIN role to manage job roles.</Typography>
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
        <Stack direction={{ xs: "column", sm: "row" }} spacing={2} sx={{ alignItems: { sm: "center" }, justifyContent: "space-between" }}>
          <Box>
            <Typography component="h1" variant="h2" sx={{ fontWeight: 750, letterSpacing: "-0.035em" }}>
              Manage job roles
            </Typography>
            <Typography color="text.secondary" sx={{ fontSize: "1.08rem", mt: 1.5 }}>
              View and update the job roles in the organisation.
            </Typography>
          </Box>
          <Button
            disabled={loadState.status !== "loaded"}
            onClick={openCreateDialog}
            variant="contained"
          >
            Create job role
          </Button>
        </Stack>
      </Stack>

      {loadState.status === "loading" && (
        <Box sx={{ display: "grid", minHeight: 200, placeItems: "center" }}>
          <CircularProgress aria-label="Loading job roles" />
        </Box>
      )}
      {loadState.status === "error" && <Alert severity="error">We couldn’t load job roles. Please try again.</Alert>}
      {loadState.status === "loaded" && loadState.jobRoles.length === 0 && (
        <Paper elevation={0} sx={{ border: "1px solid", borderColor: "divider", p: 4 }}>
          <Typography color="text.secondary">No job roles found.</Typography>
        </Paper>
      )}
      {loadState.status === "loaded" && loadState.jobRoles.length > 0 && (
        <TableContainer component={Paper} elevation={0} sx={{ border: "1px solid", borderColor: "divider" }}>
          <Table aria-label="Job roles">
            <TableHead><TableRow>
              <TableCell sx={{ fontWeight: 750 }}>Name</TableCell>
              <TableCell align="right" sx={{ fontWeight: 750 }}>Actions</TableCell>
            </TableRow></TableHead>
            <TableBody>
              {loadState.jobRoles.map((jobRole) => (
                <TableRow key={jobRole.id} hover>
                  <TableCell sx={{ fontWeight: 650 }}>{jobRole.name}</TableCell>
                  <TableCell align="right">
                    <IconButton aria-label={`Edit ${jobRole.name}`} onClick={() => openEditDialog(jobRole)} size="small">
                      <SvgIcon fontSize="small" aria-hidden="true"><path d="M3 17.25V21h3.75L17.81 9.94l-3.75-3.75L3 17.25zm17.71-10.04a1 1 0 0 0 0-1.42l-2.5-2.5a1 1 0 0 0-1.42 0l-1.96 1.96 3.75 3.75 2.13-1.79z" /></SvgIcon>
                    </IconButton>
                    <IconButton aria-label={`Delete ${jobRole.name}`} onClick={() => openDeleteDialog(jobRole)} size="small">
                      <SvgIcon fontSize="small" aria-hidden="true"><path d="M6 19c0 1.1.9 2 2 2h8c1.1 0 2-.9 2-2V7H6v12zM8 9h8v10H8V9zm7.5-5-1-1h-5l-1 1H5v2h14V4z" /></SvgIcon>
                    </IconButton>
                  </TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </TableContainer>
      )}

      <Dialog aria-labelledby="job-role-dialog-title" fullWidth maxWidth="sm" onClose={closeJobRoleDialog} open={jobRoleDialog !== null}>
        <DialogTitle id="job-role-dialog-title">{jobRoleDialog?.mode === "edit" ? "Edit job role" : "Create job role"}</DialogTitle>
        <Box component="form" onSubmit={(event) => void saveJobRole(event)}>
          <DialogContent>
            <Stack spacing={2.5} sx={{ pt: 1 }}>
              {saveError && <Alert severity="error">We couldn’t save this job role. Please try again.</Alert>}
              <TextField autoFocus disabled={saving} fullWidth label="Name" onChange={(event) => setDraftName(event.target.value)} required value={draftName} />
            </Stack>
          </DialogContent>
          <DialogActions sx={{ px: 3, pb: 2.5 }}>
            <Button disabled={saving} onClick={closeJobRoleDialog}>Cancel</Button>
            <Button disabled={saving || !canSave} type="submit" variant="contained">
              {saving ? "Saving…" : jobRoleDialog?.mode === "edit" ? "Save changes" : "Create"}
            </Button>
          </DialogActions>
        </Box>
      </Dialog>

      <Dialog aria-labelledby="delete-job-role-title" onClose={closeDeleteDialog} open={deleteTarget !== null}>
        <DialogTitle id="delete-job-role-title">Delete job role</DialogTitle>
        <DialogContent>
          <Stack spacing={2}>
            <DialogContentText>Delete {deleteTarget?.name}? This action cannot be undone.</DialogContentText>
            {deleteError === "in-use" && (
              <Alert severity="error">Reassign users from this job role before deleting it.</Alert>
            )}
            {deleteError === "generic" && (
              <Alert severity="error">We couldn’t delete this job role. Please try again.</Alert>
            )}
          </Stack>
        </DialogContent>
        <DialogActions>
          <Button disabled={deleting} onClick={closeDeleteDialog}>Cancel</Button>
          <Button color="error" disabled={deleting} onClick={() => void deleteJobRole()} variant="contained">
            {deleting ? "Deleting…" : "Delete"}
          </Button>
        </DialogActions>
      </Dialog>
    </Stack>
  );
}

export default JobRolesRoute;
