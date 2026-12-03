import { zImportIdempotencyKey, zUndoHistoryRangeBody } from "../../api/generated/zod.gen";
import type { HistoryRangeRequest } from "./model";
import type { HistoryOperation } from "./history-selection";

export type PendingHistoryRange = {
  operation: HistoryOperation;
  body: HistoryRangeRequest;
  key: string;
  receiptId: string | null;
};
const storageKey = (actor: string) => `organisation-history-range:${actor}`;

// Recovery contains IDs and the reviewed revision only; personal history stays
// in memory. Scope it to the local actor, just like the server's receipt key.
export function readHistoryRecovery(actor: string): PendingHistoryRange | null {
  try {
    return parseRecovery(sessionStorage.getItem(storageKey(actor)));
  } catch {
    return null;
  }
}
function parseRecovery(value: string | null): PendingHistoryRange | null {
  try {
    const raw: unknown = JSON.parse(value ?? "null");
    if (
      !raw ||
      typeof raw !== "object" ||
      !("operation" in raw) ||
      !("body" in raw) ||
      !("key" in raw) ||
      !("receiptId" in raw)
    )
      return null;
    const body = zUndoHistoryRangeBody.safeParse(raw.body),
      key = zImportIdempotencyKey.safeParse(raw.key);
    if (!body.success || !key.success || (raw.operation !== "undo" && raw.operation !== "redo"))
      return null;
    if (raw.receiptId !== null && !zImportIdempotencyKey.safeParse(raw.receiptId).success)
      return null;
    return {
      operation: raw.operation,
      body: body.data,
      key: key.data,
      receiptId: raw.receiptId as string | null,
    };
  } catch {
    return null;
  }
}
type RecoveryWriteResult =
  | { status: "saved" | "unavailable" }
  | { status: "superseded"; current: PendingHistoryRange | null };

// A receipt ID may evolve, but the idempotent command's identity cannot. Compare
// synchronously before every write/remove so delayed callbacks cannot claim a
// slot that another range owns. A new range may claim only an empty slot.
export function saveHistoryRecovery(
  actor: string,
  pending: PendingHistoryRange | null,
  expected: PendingHistoryRange | null,
): RecoveryWriteResult {
  try {
    const current = parseRecovery(sessionStorage.getItem(storageKey(actor)));
    if (
      !sameHistoryAttempt(current, expected) ||
      (pending && expected && !sameHistoryAttempt(pending, expected))
    )
      return { status: "superseded", current };
    if (pending) sessionStorage.setItem(storageKey(actor), JSON.stringify(pending));
    else if (expected) sessionStorage.removeItem(storageKey(actor));
    return { status: "saved" };
  } catch {
    return { status: "unavailable" };
  }
}
export function sameHistoryAttempt(
  left: PendingHistoryRange | null,
  right: PendingHistoryRange | null,
): boolean {
  if (!left || !right) return left === right;
  return (
    left.key === right.key &&
    left.operation === right.operation &&
    left.body.expectedRevision === right.body.expectedRevision &&
    left.body.targetChangeSetIds.length === right.body.targetChangeSetIds.length &&
    left.body.targetChangeSetIds.every((id, index) => id === right.body.targetChangeSetIds[index])
  );
}
