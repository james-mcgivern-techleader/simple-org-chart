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
    const raw: unknown = JSON.parse(sessionStorage.getItem(storageKey(actor)) ?? "null");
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
export function saveHistoryRecovery(actor: string, pending: PendingHistoryRange | null): boolean {
  try {
    if (pending) sessionStorage.setItem(storageKey(actor), JSON.stringify(pending));
    else sessionStorage.removeItem(storageKey(actor));
    return true;
  } catch {
    return false;
  }
}
