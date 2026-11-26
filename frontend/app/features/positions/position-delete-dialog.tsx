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
import { useEffect, useRef, useState } from "react";
import type { DeletePositionResult } from "./api";
import type { PositionOption } from "./model";
type Props = {
  position: PositionOption;
  hasReports: boolean;
  onDelete: (id: string) => Promise<DeletePositionResult>;
  onClose: () => void;
};
export function PositionDeleteDialog({
  position,
  hasReports,
  onDelete,
  onClose,
}: Props) {
  const [deleting, setDeleting] = useState(false);
  const [error, setError] = useState<DeletePositionResult | null>(null);
  const mounted = useRef(true);
  const pending = useRef(false);
  useEffect(() => {
    mounted.current = true;
    return () => {
      mounted.current = false;
    };
  }, []);
  const reason =
    position.occupant !== null
      ? "occupied"
      : hasReports
        ? "has-reports"
        : error;
  function close() {
    if (!pending.current) onClose();
  }
  async function remove() {
    if (pending.current || reason === "occupied" || reason === "has-reports")
      return;
    pending.current = true;
    setDeleting(true);
    setError(null);
    try {
      const result = await onDelete(position.id);
      if (!mounted.current) return;
      if (result === "deleted") onClose();
      else setError(result);
    } catch {
      if (mounted.current) setError("failure");
    } finally {
      pending.current = false;
      if (mounted.current) setDeleting(false);
    }
  }
  return (
    <Dialog open onClose={close} aria-labelledby="delete-position-title">
      <DialogTitle id="delete-position-title">Delete position</DialogTitle>
      <DialogContent>
        <Stack spacing={2}>
          <DialogContentText>
            Delete {position.jobRoleName}? This action cannot be undone.
          </DialogContentText>
          {reason && (
            <Alert severity="error">
              {reason === "occupied"
                ? "Reassign or delete the occupant before deleting this position."
                : reason === "has-reports"
                  ? "Reassign reporting positions before deleting this position."
                  : "We couldn’t delete this position. Please try again."}
            </Alert>
          )}
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button disabled={deleting} onClick={close}>
          Cancel
        </Button>
        <Button
          color="error"
          variant="contained"
          disabled={
            deleting || reason === "occupied" || reason === "has-reports"
          }
          onClick={() => void remove()}
        >
          {deleting ? "Deleting…" : "Delete"}
        </Button>
      </DialogActions>
    </Dialog>
  );
}
