import {
  Alert,
  Button,
  Dialog,
  DialogActions,
  DialogContent,
  DialogContentText,
  DialogTitle,
} from "@mui/material";
import type { HistorySummary } from "./model";
import type { HistoryOperation } from "./history-selection";

export type HistoryControlDialogProps = {
  open: boolean;
  operation: HistoryOperation;
  entries: HistorySummary[];
  onClose: () => void;
  onConfirm: () => void;
};

export function HistoryControlDialog({
  open,
  operation,
  entries,
  onClose,
  onConfirm,
}: HistoryControlDialogProps) {
  return (
    <Dialog
      open={open}
      onClose={onClose}
      aria-labelledby="history-confirm-title"
      aria-describedby="history-confirm-description"
      fullWidth
      maxWidth="sm"
    >
      <DialogTitle id="history-confirm-title">Review {operation} range</DialogTitle>
      <DialogContent>
        <DialogContentText id="history-confirm-description">
          These changes execute one at a time in the order below. If a change fails, earlier
          successes remain committed and later changes are not attempted.
        </DialogContentText>
        <ol>
          {entries.map((entry) => (
            <li key={entry.id}>
              Revision {entry.revision}: {entry.prose}
            </li>
          ))}
        </ol>
        <Alert severity="warning">
          This changes the organisation for everyone. Each change is checked again before it runs.
        </Alert>
      </DialogContent>
      <DialogActions>
        <Button autoFocus onClick={onClose}>
          Cancel
        </Button>
        <Button
          color="warning"
          variant="contained"
          onClick={onConfirm}
          disabled={entries.length === 0}
        >
          Confirm {operation}
        </Button>
      </DialogActions>
    </Dialog>
  );
}
