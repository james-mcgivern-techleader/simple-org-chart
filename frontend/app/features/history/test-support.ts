import type {
  HistoryDetail,
  HistoryHead,
  HistoryPage,
  HistoryRangeReceipt,
  HistorySummary,
} from "../../api/generated/types.gen";

export const historyIds = {
  baseline: "019a1a1a-1111-7111-8111-111111111110",
  first: "019a1a1a-1111-7111-8111-111111111111",
  second: "019a1a1a-1111-7111-8111-111111111112",
  third: "019a1a1a-1111-7111-8111-111111111113",
  actor: "019a1a1a-1111-7111-8111-111111111114",
  receipt: "019a1a1a-1111-7111-8111-111111111115",
  key: "019a1a1a-1111-7111-8111-111111111116",
};

export function historyHeadFixture(): HistoryHead {
  return {
    revision: 3,
    latestChangeSetId: historyIds.third,
    activeChangeSetId: historyIds.third,
    nextRedoChangeSetId: null,
    undoDepth: 3,
    redoDepth: 0,
    undoAvailable: true,
    redoAvailable: false,
    headToken: "revision-3",
  };
}

export function historySummaryFixture(): HistorySummary {
  return {
    id: historyIds.third,
    revision: 3,
    committedAt: "2026-12-03T12:30:00.123456Z",
    actor: { id: historyIds.actor, displayName: "Alex Morgan" },
    kind: "ORDINARY",
    source: "ADMINISTRATOR_EDIT",
    proseVersion: 1,
    prose: "Alex Morgan changed a team",
    eventCount: 1,
    affectedSubjects: [{ type: "team", id: historyIds.first, displayName: "Product" }],
    stackStatus: "APPLIED",
    undoEligible: true,
    redoEligible: false,
    targetChangeSetId: null,
    importPreviewId: null,
    receiptId: null,
    importSummary: null,
  };
}

export function historyPageFixture(): HistoryPage {
  return { items: [historySummaryFixture()], nextBeforeRevision: null, head: historyHeadFixture() };
}

export function historyDetailFixture(): HistoryDetail {
  return {
    summary: historySummaryFixture(),
    head: historyHeadFixture(),
    events: [
      {
        sequence: 0,
        eventType: "team.details-changed",
        proseVersion: 1,
        subject: { type: "team", id: historyIds.first, displayName: "Product" },
        prose: "Team changed from Product to Platform",
        changes: [
          {
            field: "name",
            label: "Name",
            previous: { values: ["Product"], references: [] },
            current: { values: ["Platform"], references: [] },
          },
        ],
      },
    ],
  };
}

export function historyReceiptFixture(): HistoryRangeReceipt {
  return {
    receiptId: historyIds.receipt,
    operation: "UNDO",
    expectedRevision: 3,
    createdAt: "2026-12-03T12:31:00Z",
    status: "FAILED",
    completedCount: 1,
    failedCount: 1,
    unstartedCount: 1,
    items: [
      {
        index: 0,
        targetChangeSetId: historyIds.third,
        status: "COMPLETED",
        controlChangeSetId: historyIds.key,
        resultingRevision: 4,
        failureCode: null,
        failureMessage: null,
      },
      {
        index: 1,
        targetChangeSetId: historyIds.second,
        status: "FAILED",
        controlChangeSetId: null,
        resultingRevision: null,
        failureCode: "UNSAFE_CHANGE",
        failureMessage: "This change cannot safely be applied",
      },
      {
        index: 2,
        targetChangeSetId: historyIds.first,
        status: "UNSTARTED",
        controlChangeSetId: null,
        resultingRevision: null,
        failureCode: null,
        failureMessage: null,
      },
    ],
    head: {
      ...historyHeadFixture(),
      revision: 4,
      headToken: "revision-4",
      latestChangeSetId: historyIds.key,
      activeChangeSetId: historyIds.second,
      nextRedoChangeSetId: historyIds.third,
      undoDepth: 2,
      redoDepth: 1,
      redoAvailable: true,
    },
  };
}
