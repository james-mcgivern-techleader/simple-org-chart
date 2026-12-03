import {
  Alert,
  Box,
  Button,
  Checkbox,
  Chip,
  CircularProgress,
  Stack,
  TableCell,
  TableRow,
  Typography,
} from "@mui/material";
import { Fragment, useRef, useState } from "react";
import type { HistoryResult } from "./api";
import type { HistoryDetail, HistorySummary } from "./model";
import { historyLabel } from "./history-selection";

export type HistoryDetailLoader = (id: string) => Promise<HistoryResult<HistoryDetail>>;
type Props = {
  entry: HistorySummary;
  selected: boolean;
  selectable: boolean;
  onSelect: () => void;
  loadDetail: HistoryDetailLoader;
  headToken: string;
  onStale: () => void;
};
export function HistoryEntry({
  entry,
  selected,
  selectable,
  onSelect,
  loadDetail,
  headToken,
  onStale,
}: Props) {
  const [open, setOpen] = useState(false);
  const [detail, setDetail] = useState<HistoryDetail | null>(null);
  const [status, setStatus] = useState<"idle" | "loading" | "error">("idle");
  const pending = useRef(false);
  async function expand() {
    setOpen((value) => !value);
    if (open || detail || pending.current) return;
    pending.current = true;
    setStatus("loading");
    const result = await loadDetail(entry.id);
    pending.current = false;
    if (result.status === "success") {
      if (result.value.head.headToken !== headToken) {
        onStale();
        return;
      }
      setDetail(result.value);
      setStatus("idle");
    } else setStatus("error");
  }
  return (
    <Fragment>
      <TableRow>
        <TableCell>
          <Checkbox
            checked={selected}
            disabled={!selectable}
            onChange={onSelect}
            slotProps={{ input: { "aria-label": `Select revision ${entry.revision}` } }}
          />
        </TableCell>
        <TableCell>
          <Typography sx={{ fontWeight: 700 }}>Revision {entry.revision}</Typography>
          <Box component="time" dateTime={entry.committedAt}>
            {new Date(entry.committedAt).toLocaleString()}
          </Box>
          <Typography variant="body2">{entry.actor.displayName}</Typography>
        </TableCell>
        <TableCell>
          <Typography>{entry.prose}</Typography>
          <Typography variant="body2" color="text.secondary">
            {historyLabel(entry.source)} · {historyLabel(entry.kind)}
          </Typography>
          {(entry.source === "CSV_USER_IMPORT" || entry.source === "ORGANISATION_JSON_IMPORT") && (
            <Typography variant="body2">
              Pre-import snapshot: revision {entry.revision - 1}
            </Typography>
          )}
          {entry.targetChangeSetId && (
            <Typography variant="caption">
              {historyLabel(entry.kind)} of change {entry.targetChangeSetId}
            </Typography>
          )}
        </TableCell>
        <TableCell>
          <Chip size="small" label={historyLabel(entry.stackStatus)} variant="outlined" />
          {entry.kind === "BASELINE" && (
            <Typography variant="caption" sx={{ display: "block" }}>
              Permanent baseline; cannot undo.
            </Typography>
          )}
        </TableCell>
        <TableCell>
          <Button
            aria-expanded={open}
            aria-controls={`history-details-${entry.id}`}
            onClick={() => void expand()}
            aria-label={`${open ? "Hide" : "Show"} details for revision ${entry.revision}`}
          >
            {open ? "Hide" : "Details"}
          </Button>
        </TableCell>
      </TableRow>
      {open && (
        <TableRow>
          <TableCell colSpan={5}>
            <Box id={`history-details-${entry.id}`}>
              {status === "loading" && (
                <CircularProgress size={20} aria-label={`Loading revision ${entry.revision}`} />
              )}
              {status === "error" && (
                <Alert severity="error">
                  Details could not be loaded. Close and reopen to retry.
                </Alert>
              )}
              {detail && <HistoryEntryDetail detail={detail} />}
            </Box>
          </TableCell>
        </TableRow>
      )}
    </Fragment>
  );
}

function HistoryEntryDetail({ detail }: { detail: HistoryDetail }) {
  if (detail.events.length === 0)
    return <Typography>The permanent completed-setup baseline is Version 0.</Typography>;
  return (
    <Stack component="ol" spacing={2}>
      {detail.events.map((event) => (
        <Box component="li" key={event.sequence}>
          <Typography sx={{ fontWeight: 650 }}>{event.prose}</Typography>
          <Box component="dl" sx={{ m: 0 }}>
            {event.changes.map((change) => (
              <Box key={change.field} sx={{ mt: 1 }}>
                <Typography component="dt" variant="body2" sx={{ fontWeight: 700 }}>
                  {change.label}
                </Typography>
                <Typography component="dd" variant="body2" sx={{ m: 0 }}>
                  Previous: {formatValue(change.previous)}
                </Typography>
                <Typography component="dd" variant="body2" sx={{ m: 0 }}>
                  New: {formatValue(change.current)}
                </Typography>
              </Box>
            ))}
          </Box>
        </Box>
      ))}
    </Stack>
  );
}
function formatValue(value: HistoryDetail["events"][number]["changes"][number]["previous"]) {
  return (
    [...value.values, ...value.references.map((reference) => reference.displayName)].join(", ") ||
    "None"
  );
}
