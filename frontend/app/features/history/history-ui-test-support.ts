import type { HistoryPage } from "./model";
import { historyHeadFixture, historyIds, historySummaryFixture } from "./test-support";

export function ledgerFixture(): HistoryPage {
  return {
    head: historyHeadFixture(),
    nextBeforeRevision: null,
    items: [historyIds.third, historyIds.second, historyIds.first, historyIds.baseline].map(
      (id, index) => ({
        ...historySummaryFixture(),
        id,
        revision: 3 - index,
        prose: `Change ${3 - index}`,
        kind: index === 3 ? "BASELINE" : "ORDINARY",
        stackStatus: index === 3 ? "BASELINE" : "APPLIED",
        undoEligible: index === 0,
      }),
    ),
  };
}

export function redoLedgerFixture(): HistoryPage {
  const page = ledgerFixture();
  return {
    ...page,
    head: {
      ...page.head,
      revision: 6,
      headToken: "revision-6",
      activeChangeSetId: historyIds.baseline,
      undoDepth: 0,
      undoAvailable: false,
      nextRedoChangeSetId: historyIds.first,
      redoAvailable: true,
      redoDepth: 3,
    },
    items: page.items.map((item) => ({
      ...item,
      stackStatus: item.kind === "BASELINE" ? "BASELINE" : "UNDONE",
      undoEligible: false,
      redoEligible: item.id === historyIds.first,
    })),
  };
}
