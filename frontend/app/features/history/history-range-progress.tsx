import { Alert, Button, LinearProgress, Paper, Stack, Typography } from "@mui/material";
import type { HistoryRangeReceipt, HistorySummary } from "./model";
import type { PendingHistoryRange } from "./history-recovery";
import { historyLabel } from "./history-selection";

export type HistoryRangeProgressProps = {
  receipt: HistoryRangeReceipt | null;
  pending: PendingHistoryRange | null;
  busy: boolean;
  message: string | null;
  storageWarning: boolean;
  entries: HistorySummary[];
  onRecover: () => void;
  onRetrieve: () => void;
};
export function HistoryRangeProgress({
  receipt,
  pending,
  busy,
  message,
  storageWarning,
  entries,
  onRecover,
  onRetrieve,
}: HistoryRangeProgressProps) {
  if (!receipt && !pending && !message) return null;
  const names = new Map(
    entries.map((entry) => [entry.id, `Revision ${entry.revision}: ${entry.prose}`]),
  );
  return (
    <Paper variant="outlined" sx={{ p: 2.5 }}>
      <Stack spacing={2}>
        <Typography component="h2" variant="h6">
          Range progress
        </Typography>
        <BoxStatus busy={busy} receipt={receipt} pending={pending} />
        {busy && <LinearProgress aria-label="Executing history range" />}
        {message && <Alert severity="warning">{message}</Alert>}
        {pending && !busy && !message && (
          <Alert severity="info">
            An unfinished range is available to recover. Recovery uses the original reviewed
            request.
          </Alert>
        )}
        {storageWarning && (
          <Alert severity="warning">
            Recovery could not be saved in this browser. Keep this page open until the range result
            is known.
          </Alert>
        )}
        {receipt && (
          <>
            <Typography>
              Receipt {receipt.receiptId} · Current revision {receipt.head.revision}
            </Typography>
            <ReceiptItems receipt={receipt} names={names} />
            {receipt.status !== "COMPLETED" && (
              <Typography>
                Completed changes remain committed. Unstarted changes have not been applied.
              </Typography>
            )}
          </>
        )}
        {pending && !busy && (
          <RecoveryActions pending={pending} onRecover={onRecover} onRetrieve={onRetrieve} />
        )}
      </Stack>
    </Paper>
  );
}
function RecoveryActions({
  pending,
  onRecover,
  onRetrieve,
}: Pick<HistoryRangeProgressProps, "onRecover" | "onRetrieve"> & {
  pending: PendingHistoryRange;
}) {
  return (
    <Stack direction="row" spacing={1}>
      <Button variant="contained" onClick={onRecover}>
        {pending.receiptId ? "Resume range" : "Recover range"}
      </Button>
      {pending.receiptId && <Button onClick={onRetrieve}>Check receipt</Button>}
    </Stack>
  );
}
function ReceiptItems({
  receipt,
  names,
}: {
  receipt: HistoryRangeReceipt;
  names: Map<string, string>;
}) {
  return (
    <ol>
      {receipt.items.map((item) => (
        <li key={item.index}>
          <Typography>
            {names.get(item.targetChangeSetId) ?? `Change ${item.targetChangeSetId}`} —{" "}
            {historyLabel(item.status)}
            {item.resultingRevision !== null ? ` at revision ${item.resultingRevision}` : ""}
          </Typography>
          {item.failureMessage && <Typography color="error">{item.failureMessage}</Typography>}
        </li>
      ))}
    </ol>
  );
}
function BoxStatus({
  busy,
  receipt,
  pending,
}: Pick<HistoryRangeProgressProps, "busy" | "receipt" | "pending">) {
  return (
    <Typography role="status" aria-live="polite" aria-atomic="true">
      {busy
        ? `Applying ${pending?.operation ?? "history"} changes one at a time…`
        : receipt
          ? `${historyLabel(receipt.status)}: ${receipt.completedCount} completed, ${receipt.failedCount} failed, ${receipt.unstartedCount} unstarted.`
          : "Range result is not yet known."}
    </Typography>
  );
}
