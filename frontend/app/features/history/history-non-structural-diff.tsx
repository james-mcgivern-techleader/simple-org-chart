import { Button, Stack, Typography } from "@mui/material";
import { useMemo, useState } from "react";
import type { HistoryDiffChange, HistoryDiffValue } from "./model";
function historyLabel(value: string) {
  const words = value.toLowerCase().replaceAll("_", " ").replaceAll("-", " ");
  return words.charAt(0).toUpperCase() + words.slice(1);
}
export function historyDiffValue(value: HistoryDiffValue): string {
  if (value.type === "ABSENT") return "None";
  if (value.type === "PHOTO_DIGEST") return `Photo metadata: ${value.values.join(", ")}`;
  if (["TEXT_LIST", "REFERENCES", "MULTI_SELECT"].includes(value.type)) {
    return JSON.stringify([
      ...value.values,
      ...value.references.map((reference) => reference.displayName),
    ]);
  }
  return (
    [...value.values, ...value.references.map((reference) => reference.displayName)].join(", ") ||
    'Empty text ("")'
  );
}
export function HistoryDiffRow({ change }: { change: HistoryDiffChange }) {
  const before = [change.previousLabel, change.previousFacetLabel].filter(Boolean).join(" — ");
  const after = [change.currentLabel, change.currentFacetLabel].filter(Boolean).join(" — ");
  return (
    <li>
      <Typography sx={{ fontWeight: 600 }}>
        {before === after ? before : `${before || "None"} → ${after || "None"}`} ·{" "}
        {historyLabel(change.field)}
      </Typography>
      <Typography sx={{ overflowWrap: "anywhere", whiteSpace: "pre-wrap" }}>
        Previous: {historyDiffValue(change.previous)} → New: {historyDiffValue(change.current)}
      </Typography>
    </li>
  );
}
export function HistoryNonStructuralDiff({ changes }: { changes: HistoryDiffChange[] }) {
  const rows = useMemo(() => changes.filter((change) => !change.structural), [changes]);
  const [page, setPage] = useState(0);
  const currentPage = Math.min(page, Math.max(0, Math.ceil(rows.length / 100) - 1));
  const groups: Record<string, HistoryDiffChange[]> = {};
  for (const row of rows.slice(currentPage * 100, (currentPage + 1) * 100)) {
    (groups[row.subjectType] ??= []).push(row);
  }
  return (
    <Stack spacing={2}>
      <Typography variant="h3">Other changes</Typography>
      {rows.length === 0 ? (
        <Typography>No non-structural changes.</Typography>
      ) : (
        <>
          <Typography role="status">
            Changes {currentPage * 100 + 1}–{Math.min((currentPage + 1) * 100, rows.length)} of{" "}
            {rows.length}
          </Typography>
          {Object.entries(groups).map(([group, items]) => (
            <section key={group} aria-label={`${historyLabel(group)} changes`}>
              <Typography variant="h4">{historyLabel(group)}</Typography>
              <ul>
                {items!.map((change) => (
                  <HistoryDiffRow key={change.id} change={change} />
                ))}
              </ul>
            </section>
          ))}
          <Stack direction="row">
            <Button disabled={currentPage === 0} onClick={() => setPage(currentPage - 1)}>
              Previous changes
            </Button>
            <Button
              disabled={(currentPage + 1) * 100 >= rows.length}
              onClick={() => setPage(currentPage + 1)}
            >
              Next changes
            </Button>
          </Stack>
        </>
      )}
    </Stack>
  );
}
