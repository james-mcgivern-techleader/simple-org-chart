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
import { JobRoleDeleteDialog, JobRoleDialog } from "./job-role-dialog";
import type { JobRole, JobRoleInput } from "./model";
import { useJobRoles } from "./use-job-roles";

type JobRoleDialogState =
  | { mode: "create" }
  | { mode: "edit"; jobRole: JobRole };

const emptyJobRole: JobRoleInput = { name: "" };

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
        You need the ADMIN role to manage job roles.
      </Typography>
      <BackToHomeLink />
    </Stack>
  );
}

function AdminJobRolesContent(): ReactElement {
  const jobRoles = useJobRoles();
  const [jobRoleDialog, setJobRoleDialog] = useState<JobRoleDialogState | null>(null);
  const [deleteTarget, setDeleteTarget] = useState<JobRole | null>(null);
  const initialValue = jobRoleDialog?.mode === "edit"
    ? { name: jobRoleDialog.jobRole.name }
    : emptyJobRole;

  async function saveJobRole(input: JobRoleInput): Promise<boolean> {
    if (!jobRoleDialog) {
      return false;
    }
    return jobRoleDialog.mode === "create"
      ? jobRoles.create(input)
      : jobRoles.update(jobRoleDialog.jobRole.id, input);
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
              Manage job roles
            </Typography>
            <Typography color="text.secondary" sx={{ fontSize: "1.08rem", mt: 1.5 }}>
              View and update the job roles in the organisation.
            </Typography>
          </Box>
          <Button
            disabled={jobRoles.state.status !== "loaded"}
            onClick={() => setJobRoleDialog({ mode: "create" })}
            variant="contained"
          >
            Create job role
          </Button>
        </Stack>
      </Stack>

      {jobRoles.state.status === "loading" && (
        <Box sx={{ display: "grid", minHeight: 200, placeItems: "center" }}>
          <CircularProgress aria-label="Loading job roles" />
        </Box>
      )}

      {jobRoles.state.status === "error" && (
        <Alert severity="error">We couldn’t load job roles. Please try again.</Alert>
      )}

      {jobRoles.state.status === "loaded" && jobRoles.state.jobRoles.length === 0 && (
        <Paper elevation={0} sx={{ border: "1px solid", borderColor: "divider", p: 4 }}>
          <Typography color="text.secondary">No job roles found.</Typography>
        </Paper>
      )}

      {jobRoles.state.status === "loaded" && jobRoles.state.jobRoles.length > 0 && (
        <TableContainer component={Paper} elevation={0} sx={{ border: "1px solid", borderColor: "divider" }}>
          <Table aria-label="Job roles">
            <TableHead>
              <TableRow>
                <TableCell sx={{ fontWeight: 750 }}>Name</TableCell>
                <TableCell align="right" sx={{ fontWeight: 750 }}>Actions</TableCell>
              </TableRow>
            </TableHead>
            <TableBody>
              {jobRoles.state.jobRoles.map((jobRole) => (
                <TableRow key={jobRole.id} hover>
                  <TableCell sx={{ fontWeight: 650 }}>{jobRole.name}</TableCell>
                  <TableCell align="right">
                    <IconButton
                      aria-label={`Edit ${jobRole.name}`}
                      onClick={() => setJobRoleDialog({ mode: "edit", jobRole })}
                      size="small"
                    >
                      <SvgIcon fontSize="small" aria-hidden="true">
                        <path d="M3 17.25V21h3.75L17.81 9.94l-3.75-3.75L3 17.25zm17.71-10.04a1 1 0 0 0 0-1.42l-2.5-2.5a1 1 0 0 0-1.42 0l-1.96 1.96 3.75 3.75 2.13-1.79z" />
                      </SvgIcon>
                    </IconButton>
                    <IconButton
                      aria-label={`Delete ${jobRole.name}`}
                      onClick={() => {
                        setJobRoleDialog(null);
                        setDeleteTarget(jobRole);
                      }}
                      size="small"
                    >
                      <SvgIcon fontSize="small" aria-hidden="true">
                        <path d="M6 19c0 1.1.9 2 2 2h8c1.1 0 2-.9 2-2V7H6v12zM8 9h8v10H8V9zm7.5-5-1-1h-5l-1 1H5v2h14V4z" />
                      </SvgIcon>
                    </IconButton>
                  </TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </TableContainer>
      )}

      <JobRoleDialog
        initialValue={initialValue}
        mode={jobRoleDialog?.mode ?? "create"}
        onClose={() => setJobRoleDialog(null)}
        onSubmit={saveJobRole}
        open={jobRoleDialog !== null}
      />
      <JobRoleDeleteDialog
        jobRole={deleteTarget}
        onClose={() => setDeleteTarget(null)}
        onDelete={jobRoles.remove}
      />
    </Stack>
  );
}

export function JobRolesPage(): ReactElement {
  const { session } = useSession();
  const isAdmin = session.authenticated && session.user.roles.includes("ADMIN");

  return isAdmin ? <AdminJobRolesContent /> : <AccessDenied />;
}
