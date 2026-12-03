import { Alert, Button, Stack, TextField, Typography } from "@mui/material";
import { useState } from "react";
import type { HistoryBoundaries } from "./model";
import type { HistoryDateAdapter } from "./history-date";
type Selection = { local: string; exact?: string; occurrence: string };
export type HistoryBoundaryPickerProps = {
  boundaries: HistoryBoundaries;
  adapter: HistoryDateAdapter;
  busy: boolean;
  onCompare: (from: string, to: string) => void;
};
function selectedInstant(selection: Selection, adapter: HistoryDateAdapter): string | null {
  if (selection.exact) return selection.exact;
  const candidates = adapter.candidates(selection.local);
  return candidates.length === 1
    ? candidates[0]
    : candidates.includes(selection.occurrence)
      ? selection.occurrence
      : null;
}
function LocalBoundary({
  label,
  selection,
  adapter,
  onChange,
  busy,
}: {
  label: string;
  selection: Selection;
  adapter: HistoryDateAdapter;
  onChange: (value: Selection) => void;
  busy: boolean;
}) {
  const candidates = adapter.candidates(selection.local);
  return (
    <Stack spacing={1}>
      <TextField
        label={`${label} local date and time`}
        type="datetime-local"
        value={selection.local}
        disabled={busy}
        onChange={(event) => onChange({ local: event.target.value, occurrence: "" })}
        slotProps={{ inputLabel: { shrink: true }, htmlInput: { step: "0.001" } }}
      />
      {candidates.length === 0 && (
        <Alert severity="warning">
          This local time does not exist or is invalid in {adapter.zone}. Choose another time.
        </Alert>
      )}
      {candidates.length > 1 && (
        <label>
          {label} occurrence{" "}
          <select
            aria-label={`${label} occurrence`}
            disabled={busy}
            value={selection.occurrence}
            onChange={(event) =>
              onChange({ ...selection, exact: undefined, occurrence: event.target.value })
            }
          >
            <option value="">Choose an occurrence</option>
            {candidates.map((value, index) => (
              <option key={value} value={value}>
                {index === 0 ? "Earlier" : "Later"}: {value}
              </option>
            ))}
          </select>
        </label>
      )}
    </Stack>
  );
}
export function HistoryBoundaryPicker({
  boundaries,
  adapter,
  busy,
  onCompare,
}: HistoryBoundaryPickerProps) {
  const initial = (instant: string): Selection => ({
    local: adapter.toLocal(instant),
    exact: instant,
    occurrence: new Date(instant).toISOString(),
  });
  const [from, setFrom] = useState(() => initial(boundaries.baseline.requestedAt));
  const [to, setTo] = useState(() => initial(boundaries.latest.requestedAt));
  const fromInstant = selectedInstant(from, adapter),
    toInstant = selectedInstant(to, adapter);
  return (
    <Stack
      component="form"
      spacing={2}
      onSubmit={(event) => {
        event.preventDefault();
        if (fromInstant && toInstant) onCompare(fromInstant, toInstant);
      }}
    >
      <Typography>
        Local time zone: {adapter.zone}. Repeated times require an occurrence; skipped times cannot
        be selected.
      </Typography>
      <Stack direction={{ xs: "column", md: "row" }} spacing={2}>
        <LocalBoundary
          label="Previous"
          selection={from}
          adapter={adapter}
          onChange={setFrom}
          busy={busy}
        />
        <LocalBoundary label="New" selection={to} adapter={adapter} onChange={setTo} busy={busy} />
      </Stack>
      <Stack direction="row" spacing={2}>
        <Button
          disabled={busy}
          onClick={() => {
            setFrom(to);
            setTo(from);
          }}
        >
          Swap dates
        </Button>
        <Button type="submit" variant="contained" disabled={busy || !fromInstant || !toInstant}>
          Compare dates
        </Button>
      </Stack>
    </Stack>
  );
}
