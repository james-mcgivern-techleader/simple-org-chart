import {
  Alert,
  Button,
  FormControl,
  FormControlLabel,
  FormLabel,
  Paper,
  Radio,
  RadioGroup,
  Stack,
  Table,
  TableBody,
  TableCell,
  TableContainer,
  TableHead,
  TableRow,
  Typography,
} from "@mui/material";
import { useState } from "react";
import type { HistoryPage, HistorySummary } from "./model";
import { HistoryEntry, type HistoryDetailLoader } from "./history-entry";
import { HistoryControlDialog } from "./history-control-dialog";
import { selectableHistory, type HistoryOperation } from "./history-selection";

export type HistoryLedgerProps = {
  page: HistoryPage;
  busy: boolean;
  onConfirm: (operation: HistoryOperation, entries: HistorySummary[]) => void;
  loadDetail: HistoryDetailLoader;
  onStale: () => void;
};
export function HistoryLedger({ page, busy, onConfirm, loadDetail, onStale }: HistoryLedgerProps) {
  const [operation, setOperation] = useState<HistoryOperation>(
    page.head.undoAvailable ? "undo" : "redo",
  );
  const [selectedCount, setSelectedCount] = useState(0);
  const [review, setReview] = useState(false);
  const eligible = selectableHistory(page, operation);
  const selected = eligible.slice(0, selectedCount);
  const available = operation === "undo" ? page.head.undoAvailable : page.head.redoAvailable;
  function confirm() {
    setReview(false);
    setSelectedCount(0);
    onConfirm(operation, selected);
  }
  return (
    <Stack spacing={2}>
      <Typography>
        Current revision {page.head.revision}. {page.head.undoDepth} undoable; {page.head.redoDepth}{" "}
        redoable.
      </Typography>
      <FormControl disabled={busy}>
        <FormLabel id="history-operation-label">Select a contiguous range</FormLabel>
        <RadioGroup
          row
          aria-labelledby="history-operation-label"
          value={operation}
          onChange={(_, value) => {
            setOperation(value as HistoryOperation);
            setSelectedCount(0);
          }}
        >
          <FormControlLabel
            value="undo"
            control={<Radio />}
            label="Undo"
            disabled={busy || !page.head.undoAvailable}
          />
          <FormControlLabel
            value="redo"
            control={<Radio />}
            label="Redo"
            disabled={busy || !page.head.redoAvailable}
          />
        </RadioGroup>
      </FormControl>
      <Typography variant="body2" color="text.secondary">
        Selecting a change includes every eligible change before it in execution order (up to 100).
        Undo runs newest first; redo restores the original order. Safety is checked again by the
        server.
      </Typography>
      {available && eligible.length === 0 && (
        <Alert severity="info">Load older changes to reach the current {operation} head.</Alert>
      )}
      {!page.head.undoAvailable && !page.head.redoAvailable && (
        <Alert severity="info">There are no changes available to undo or redo.</Alert>
      )}
      <Button
        variant="contained"
        color="warning"
        disabled={busy || selected.length === 0}
        onClick={() => setReview(true)}
        sx={{ alignSelf: "flex-start" }}
      >
        Review {operation} ({selected.length})
      </Button>
      {page.items.length === 0 ? (
        <Typography>No history entries found.</Typography>
      ) : (
        <TableContainer component={Paper} variant="outlined">
          <Table aria-label="Organisation change history">
            <TableHead>
              <TableRow>
                <TableCell>Select</TableCell>
                <TableCell>When and who</TableCell>
                <TableCell>Change</TableCell>
                <TableCell>Status</TableCell>
                <TableCell>Details</TableCell>
              </TableRow>
            </TableHead>
            <TableBody>
              {page.items.map((entry) => {
                const index = eligible.findIndex((item) => item.id === entry.id);
                return (
                  <HistoryEntry
                    key={entry.id}
                    entry={entry}
                    selected={index >= 0 && index < selectedCount}
                    selectable={!busy && index >= 0}
                    onSelect={() => setSelectedCount(index < selectedCount ? index : index + 1)}
                    loadDetail={loadDetail}
                    headToken={page.head.headToken}
                    onStale={onStale}
                  />
                );
              })}
            </TableBody>
          </Table>
        </TableContainer>
      )}
      <HistoryControlDialog
        open={review && !busy}
        operation={operation}
        entries={selected}
        onClose={() => setReview(false)}
        onConfirm={confirm}
      />
    </Stack>
  );
}
