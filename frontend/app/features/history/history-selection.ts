import type { HistoryPage, HistorySummary } from "./model";

export type HistoryOperation = "undo" | "redo";
export const HISTORY_RANGE_LIMIT = 100;

// Pages contain an uninterrupted interval of ledger revisions. Filtering its
// server-projected branch statuses therefore preserves the eligible stack order.
export function selectableHistory(
  page: HistoryPage,
  operation: HistoryOperation,
): HistorySummary[] {
  const undo = operation === "undo";
  const head = undo ? page.head.activeChangeSetId : page.head.nextRedoChangeSetId;
  if (!(undo ? page.head.undoAvailable : page.head.redoAvailable)) return [];
  const entries = page.items
    .filter(
      (item) => item.kind === "ORDINARY" && item.stackStatus === (undo ? "APPLIED" : "UNDONE"),
    )
    .sort((a, b) => (undo ? b.revision - a.revision : a.revision - b.revision));
  if (entries[0]?.id !== head || !(undo ? entries[0].undoEligible : entries[0].redoEligible))
    return [];
  return entries.slice(0, HISTORY_RANGE_LIMIT);
}

export function historyLabel(value: string): string {
  const labels: Record<string, string> = {
    BASELINE: "Version 0 baseline",
    ORDINARY: "Ordinary change",
    UNDO: "Undo",
    REDO: "Redo",
    ADMINISTRATOR_EDIT: "Administrator edit",
    SELF_SERVICE_EDIT: "Self-service edit",
    AUTHENTICATION: "Authentication",
    CSV_USER_IMPORT: "CSV user import",
    ORGANISATION_JSON_IMPORT: "Organisation JSON import",
    APPLIED: "Applied",
    UNDONE: "Undone",
    ABANDONED: "No longer redoable",
    CONTROL: "Control",
    COMPLETED: "Completed",
    FAILED: "Failed",
    STALE: "Stale",
    UNSTARTED: "Unstarted",
    IN_PROGRESS: "In progress",
  };
  return labels[value] ?? value;
}
