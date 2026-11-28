import {
  Alert,
  Box,
  Button,
  Dialog,
  DialogActions,
  DialogContent,
  DialogContentText,
  DialogTitle,
  Stack,
  TextField,
} from "@mui/material";
import { useState, type FormEvent, type ReactElement } from "react";

import type { DeleteJobRoleResult } from "./api";
import type { JobRole, JobRoleInput } from "./model";

export type JobRoleDialogMode = "create" | "edit";

type JobRoleDialogProps = {
  initialValue: JobRoleInput;
  mode: JobRoleDialogMode;
  onClose: () => void;
  onSubmit: (input: JobRoleInput) => Promise<boolean>;
  open: boolean;
};

function JobRoleDialogContent({
  initialValue,
  mode,
  onClose,
  onSubmit,
  open,
}: JobRoleDialogProps): ReactElement {
  const [draftName, setDraftName] = useState(initialValue.name);
  const [saving, setSaving] = useState(false);
  const [saveError, setSaveError] = useState(false);
  const canSave = draftName.trim().length > 0;

  function close(): void {
    if (!saving) {
      onClose();
    }
  }

  async function submit(event: FormEvent<HTMLFormElement>): Promise<void> {
    event.preventDefault();
    if (!canSave || saving) {
      return;
    }
    setSaving(true);
    setSaveError(false);
    try {
      if (await onSubmit({ name: draftName })) {
        onClose();
      } else {
        setSaveError(true);
      }
    } catch {
      setSaveError(true);
    } finally {
      setSaving(false);
    }
  }

  return (
    <Dialog
      aria-labelledby="job-role-dialog-title"
      fullWidth
      maxWidth="sm"
      onClose={close}
      open={open}
    >
      <DialogTitle id="job-role-dialog-title">
        {mode === "create" ? "Create job role" : "Edit job role"}
      </DialogTitle>
      <Box component="form" onSubmit={(event) => void submit(event)}>
        <DialogContent>
          <Stack spacing={2.5} sx={{ pt: 1 }}>
            {saveError && (
              <Alert severity="error">We couldn’t save this job role. Please try again.</Alert>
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
          </Stack>
        </DialogContent>
        <DialogActions sx={{ px: 3, pb: 2.5 }}>
          <Button disabled={saving} onClick={close}>
            Cancel
          </Button>
          <Button disabled={saving || !canSave} type="submit" variant="contained">
            {saving ? "Saving…" : mode === "create" ? "Create" : "Save changes"}
          </Button>
        </DialogActions>
      </Box>
    </Dialog>
  );
}

export function JobRoleDialog(props: JobRoleDialogProps): ReactElement {
  const draftKey = props.open ? `${props.mode}:${props.initialValue.name}` : "closed";
  return <JobRoleDialogContent key={draftKey} {...props} />;
}

type JobRoleDeleteDialogProps = {
  jobRole: JobRole | null;
  onClose: () => void;
  onDelete: (id: string) => Promise<DeleteJobRoleResult>;
};

type DeleteError = "in-use" | "generic" | null;

function JobRoleDeleteDialogContent({
  jobRole,
  onClose,
  onDelete,
}: JobRoleDeleteDialogProps): ReactElement {
  const [deleting, setDeleting] = useState(false);
  const [deleteError, setDeleteError] = useState<DeleteError>(null);

  function close(): void {
    if (!deleting) {
      onClose();
    }
  }

  async function confirmDelete(): Promise<void> {
    if (!jobRole || deleting) {
      return;
    }
    setDeleting(true);
    setDeleteError(null);
    try {
      const result = await onDelete(jobRole.id);
      if (result === "deleted") {
        onClose();
      } else {
        setDeleteError(result === "in-use" ? "in-use" : "generic");
      }
    } catch {
      setDeleteError("generic");
    } finally {
      setDeleting(false);
    }
  }

  return (
    <Dialog aria-labelledby="delete-job-role-title" onClose={close} open={jobRole !== null}>
      <DialogTitle id="delete-job-role-title">Delete job role</DialogTitle>
      <DialogContent>
        <Stack spacing={2}>
          <DialogContentText>
            Delete {jobRole?.name}? This action cannot be undone.
          </DialogContentText>
          {deleteError === "in-use" && (
            <Alert severity="error">Reassign users from this job role before deleting it.</Alert>
          )}
          {deleteError === "generic" && (
            <Alert severity="error">We couldn’t delete this job role. Please try again.</Alert>
          )}
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button disabled={deleting} onClick={close}>
          Cancel
        </Button>
        <Button
          color="error"
          disabled={deleting}
          onClick={() => void confirmDelete()}
          variant="contained"
        >
          {deleting ? "Deleting…" : "Delete"}
        </Button>
      </DialogActions>
    </Dialog>
  );
}

export function JobRoleDeleteDialog(props: JobRoleDeleteDialogProps): ReactElement {
  const targetKey = props.jobRole?.id ?? "closed";
  return <JobRoleDeleteDialogContent key={targetKey} {...props} />;
}
