import {
  Alert,
  Button,
  Dialog,
  DialogActions,
  DialogContent,
  DialogContentText,
  DialogTitle,
  Stack,
} from "@mui/material";
import { useState, type ReactElement } from "react";

import type { DeleteUserResult } from "./api";
import type { User } from "./model";

type UserDeleteDialogProps = {
  user: User | null;
  onClose: () => void;
  onDelete: (id: string) => Promise<DeleteUserResult>;
};

type DeleteError = Exclude<DeleteUserResult, "deleted"> | null;

const deleteErrorMessages: Record<Exclude<DeleteError, null>, string> = {
  "in-use": "Reassign this user’s direct reports before deleting them.",
  "administrator-required": "Assign another administrator before deleting this user.",
  "self-delete": "You cannot delete your own account.",
  "failure": "We couldn’t delete this user. Please try again.",
};

function UserDeleteDialogContent({
  user,
  onClose,
  onDelete,
}: UserDeleteDialogProps): ReactElement {
  const [deleting, setDeleting] = useState(false);
  const [deleteError, setDeleteError] = useState<DeleteError>(null);

  function close(): void {
    if (!deleting) onClose();
  }

  async function confirmDelete(): Promise<void> {
    if (!user || deleting) return;
    setDeleting(true);
    setDeleteError(null);
    try {
      const result = await onDelete(user.id);
      if (result === "deleted") onClose();
      else setDeleteError(result);
    } catch {
      setDeleteError("failure");
    } finally {
      setDeleting(false);
    }
  }

  return (
    <Dialog aria-labelledby="delete-user-title" onClose={close} open={user !== null}>
      <DialogTitle id="delete-user-title">Delete user</DialogTitle>
      <DialogContent>
        <Stack spacing={2}>
          <DialogContentText>
            Delete {user?.fullName}? This action cannot be undone.
          </DialogContentText>
          {deleteError !== null && (
            <Alert severity="error">{deleteErrorMessages[deleteError]}</Alert>
          )}
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button disabled={deleting} onClick={close}>Cancel</Button>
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

export function UserDeleteDialog(props: UserDeleteDialogProps): ReactElement {
  const targetKey = props.user?.id ?? "closed";
  return <UserDeleteDialogContent key={targetKey} {...props} />;
}
