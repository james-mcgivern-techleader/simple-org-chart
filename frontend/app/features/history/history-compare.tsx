import { Alert, Button, CircularProgress, Stack, Typography } from "@mui/material";
import { useEffect, useRef, useState } from "react";
import type { ApiRequest } from "../../auth/session";
import { compareHistory, loadHistoryBoundaries, type HistoryResult } from "./api";
import type { HistoryBoundaries, HistoryBoundary, HistoryCompare as Comparison } from "./model";
import { createHistoryDateAdapter, type HistoryDateAdapter } from "./history-date";
import { HistoryBoundaryPicker } from "./history-boundary-picker";
import { HistoryCompareChart } from "./history-compare-chart";
import { HistoryNonStructuralDiff } from "./history-non-structural-diff";
function compareError(result: HistoryResult<unknown>): string {
  if (result.status === "rejected") {
    const messages: Record<string, string> = {
      HISTORY_BEFORE_BASELINE:
        "One date is before Version 0. Choose a date at or after the baseline.",
      HISTORY_INTEGRITY_ERROR:
        "Historical data could not be verified. Try again or contact an administrator.",
      HISTORY_COMPARISON_LIMIT:
        "This comparison exceeds the available resources. Try a smaller date range.",
      HISTORY_UNAVAILABLE: "History is temporarily unavailable. Try again.",
    };
    return messages[result.error.code] ?? "Unable to compare these dates. Try again.";
  }
  if (result.status === "access-denied" || result.status === "anonymous")
    return "Administrator access is required to compare history.";
  return "Unable to load the comparison. Try again.";
}
function Boundary({
  label,
  boundary,
  adapter,
}: {
  label: string;
  boundary: HistoryBoundary;
  adapter: HistoryDateAdapter;
}) {
  return (
    <section aria-label={`${label} boundary`}>
      <Typography variant="h3">{label} date</Typography>
      <Typography>
        Requested:{" "}
        <time dateTime={boundary.requestedAt}>
          {adapter.toLocal(boundary.requestedAt)} ({adapter.zone}) · {boundary.requestedAt}
        </time>
      </Typography>
      <Typography>
        Resolved revision {boundary.revision}:{" "}
        <time dateTime={boundary.committedAt}>
          {adapter.toLocal(boundary.committedAt)} ({adapter.zone}) · {boundary.committedAt}
        </time>
      </Typography>
    </section>
  );
}
export type HistoryCompareProps = { request: ApiRequest; adapter?: HistoryDateAdapter };
export function HistoryCompare({ request, adapter: providedAdapter }: HistoryCompareProps) {
  const [defaultAdapter] = useState(() => createHistoryDateAdapter());
  const adapter = providedAdapter ?? defaultAdapter;
  const [boundaries, setBoundaries] = useState<HistoryBoundaries | null>(null);
  const [comparison, setComparison] = useState<Comparison | null>(null);
  const [busy, setBusy] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [retry, setRetry] = useState(0);
  const generation = useRef(Symbol());
  useEffect(() => {
    let active = true;
    const current = Symbol();
    generation.current = current;
    void loadHistoryBoundaries(request).then(async (result) => {
      if (!active || current !== generation.current) return;
      if (result.status !== "success") {
        setError(compareError(result));
        setBusy(false);
        return;
      }
      setBoundaries(result.value);
      const compared = await compareHistory(
        request,
        result.value.baseline.requestedAt,
        result.value.latest.requestedAt,
      );
      if (!active || current !== generation.current) return;
      if (compared.status === "success") setComparison(compared.value);
      else setError(compareError(compared));
      setBusy(false);
    });
    return () => {
      active = false;
      generation.current = Symbol();
    };
  }, [request, retry]);
  async function compare(from: string, to: string) {
    const current = Symbol();
    generation.current = current;
    setBusy(true);
    setError(null);
    setComparison(null);
    const result = await compareHistory(request, from, to);
    if (current !== generation.current) return;
    if (result.status === "success") setComparison(result.value);
    else setError(compareError(result));
    setBusy(false);
  }
  return (
    <Stack spacing={3}>
      <Typography variant="h2">Compare organisation dates</Typography>
      {boundaries && (
        <HistoryBoundaryPicker
          boundaries={boundaries}
          adapter={adapter}
          busy={busy}
          onCompare={(from, to) => void compare(from, to)}
        />
      )}
      {busy && <CircularProgress aria-label="Loading historical comparison" />}
      {error && <Alert severity="error">{error}</Alert>}
      {!boundaries && !busy && (
        <Button
          onClick={() => {
            setError(null);
            setBusy(true);
            setRetry((value) => value + 1);
          }}
        >
          Retry comparison
        </Button>
      )}
      {comparison && (
        <>
          <Stack spacing={2}>
            <Boundary label="Previous" boundary={comparison.from} adapter={adapter} />
            <Boundary label="New" boundary={comparison.to} adapter={adapter} />
          </Stack>
          {comparison.from.revision === comparison.to.revision && (
            <Alert severity="info">
              Both dates resolve to the same revision. There are no differences.
            </Alert>
          )}
          <HistoryCompareChart
            key={`${comparison.from.requestedAt}:${comparison.to.requestedAt}`}
            comparison={comparison}
          />
          <HistoryNonStructuralDiff
            key={`diff:${comparison.from.requestedAt}:${comparison.to.requestedAt}`}
            changes={comparison.diff.changes}
          />
        </>
      )}
    </Stack>
  );
}
