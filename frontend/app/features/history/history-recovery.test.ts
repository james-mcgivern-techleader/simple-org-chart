import { beforeEach, describe, expect, it } from "vitest";
import {
  readHistoryRecovery,
  saveHistoryRecovery,
  type PendingHistoryRange,
} from "./history-recovery";
import { historyIds } from "./test-support";

const attempt = (): PendingHistoryRange => ({
  operation: "undo",
  body: { expectedRevision: 3, targetChangeSetIds: [historyIds.third, historyIds.second] },
  key: historyIds.key,
  receiptId: null,
});
beforeEach(() => sessionStorage.clear());
describe("history recovery ownership", () => {
  it.each(["key", "revision", "targets", "operation"] as const)(
    "does not overwrite or remove a different %s owner",
    (field) => {
      const old = attempt();
      const current = attempt();
      if (field === "key") current.key = historyIds.receipt;
      if (field === "revision") current.body.expectedRevision = 4;
      if (field === "targets") current.body.targetChangeSetIds.reverse();
      if (field === "operation") current.operation = "redo";
      sessionStorage.setItem(
        `organisation-history-range:${historyIds.actor}`,
        JSON.stringify(current),
      );
      saveHistoryRecovery(historyIds.actor, { ...old, receiptId: historyIds.receipt }, old);
      expect(readHistoryRecovery(historyIds.actor)).toEqual(current);
      saveHistoryRecovery(historyIds.actor, null, old);
      expect(readHistoryRecovery(historyIds.actor)).toEqual(current);
    },
  );
  it("claims only an empty actor slot and updates/removes only the owning attempt", () => {
    const first = attempt();
    saveHistoryRecovery(historyIds.actor, first, null);
    const second = { ...attempt(), key: historyIds.receipt };
    saveHistoryRecovery(historyIds.actor, second, null);
    expect(readHistoryRecovery(historyIds.actor)).toEqual(first);
    saveHistoryRecovery(historyIds.first, second, null);
    saveHistoryRecovery(historyIds.actor, { ...first, receiptId: historyIds.receipt }, first);
    expect(readHistoryRecovery(historyIds.actor)?.receiptId).toBe(historyIds.receipt);
    saveHistoryRecovery(historyIds.actor, null, first);
    expect(readHistoryRecovery(historyIds.actor)).toBeNull();
    expect(readHistoryRecovery(historyIds.first)).toEqual(second);
  });
});
