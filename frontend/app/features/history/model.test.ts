import { describe, expect, it } from "vitest";
import {
  parseHistoryDetail,
  parseHistoryHead,
  parseHistoryPage,
  parseHistoryRangeReceipt,
} from "./model";
import {
  historyDetailFixture,
  historyHeadFixture,
  historyPageFixture,
  historyReceiptFixture,
} from "./test-support";

describe("history transport parsing", () => {
  it("accepts complete pages, ordered before/after details, heads and durable partial receipts", () => {
    expect(parseHistoryPage(historyPageFixture())).toEqual(historyPageFixture());
    expect(parseHistoryDetail(historyDetailFixture())).toEqual(historyDetailFixture());
    expect(parseHistoryHead(historyHeadFixture())).toEqual(historyHeadFixture());
    expect(parseHistoryRangeReceipt(historyReceiptFixture())).toEqual(historyReceiptFixture());
  });

  it.each(["kind", "source", "stackStatus"])("rejects an unknown summary %s", (field) => {
    const page = historyPageFixture();
    Object.assign(page.items[0], { [field]: "FUTURE" });
    expect(parseHistoryPage(page)).toBeNull();
  });
  it.each(["bad", "1-1-1-1-1", "019a1a1a-1111-7111-8111-111111111111\n"])(
    "rejects malformed UUID %s",
    (id) => {
      expect(parseHistoryHead({ ...historyHeadFixture(), activeChangeSetId: id })).toBeNull();
    },
  );
  it.each(["today", "2026-02-30T12:00:00Z", "2026-12-03", "2026-12-03T12:00:00"])(
    "rejects malformed instant %s",
    (committedAt) => {
      const page = historyPageFixture();
      page.items[0].committedAt = committedAt;
      expect(parseHistoryPage(page)).toBeNull();
    },
  );
  it("requires both before and after shapes and their value/reference arrays", () => {
    for (const field of ["previous", "current"] as const) {
      const detail = historyDetailFixture();
      Reflect.deleteProperty(detail.events[0].changes[0], field);
      expect(parseHistoryDetail(detail)).toBeNull();
      const absent = historyDetailFixture();
      Reflect.deleteProperty(absent.events[0].changes[0][field], "references");
      expect(parseHistoryDetail(absent)).toBeNull();
    }
  });
  it("requires captured actor and reference identities", () => {
    const page = historyPageFixture();
    Object.assign(page.items[0].actor, { id: null });
    expect(parseHistoryPage(page)).toBeNull();
    for (const field of ["type", "id", "displayName"]) {
      const detail = historyDetailFixture();
      Reflect.deleteProperty(detail.events[0].subject, field);
      expect(parseHistoryDetail(detail)).toBeNull();
    }
  });
  it("accepts completed, in-progress, stale and redo receipts", () => {
    const partial = historyReceiptFixture();
    const completed = {
      ...partial,
      operation: "REDO",
      status: "COMPLETED",
      failedCount: 0,
      unstartedCount: 0,
      items: [partial.items[0]],
    };
    expect(parseHistoryRangeReceipt(completed)).toEqual(completed);
    const pending = {
      ...partial.items[1],
      status: "UNSTARTED",
      failureCode: null,
      failureMessage: null,
    };
    const inProgress = {
      ...partial,
      status: "IN_PROGRESS",
      failedCount: 0,
      unstartedCount: 2,
      items: [partial.items[0], pending, partial.items[2]],
    };
    expect(parseHistoryRangeReceipt(inProgress)).toEqual(inProgress);
    const stale = {
      ...partial,
      status: "STALE",
      items: [
        partial.items[0],
        { ...partial.items[1], status: "STALE", failureCode: "HISTORY_CHANGED" },
        partial.items[2],
      ],
    };
    expect(parseHistoryRangeReceipt(stale)).toEqual(stale);
  });
  it("rejects unknown event contracts, prose versions and reference types", () => {
    const detail = historyDetailFixture();
    Object.assign(detail.events[0], { eventType: "future.event" });
    expect(parseHistoryDetail(detail)).toBeNull();
    expect(
      parseHistoryDetail({
        ...historyDetailFixture(),
        events: [{ ...historyDetailFixture().events[0], proseVersion: 2 }],
      }),
    ).toBeNull();
    expect(
      parseHistoryDetail({
        ...historyDetailFixture(),
        events: [
          {
            ...historyDetailFixture().events[0],
            subject: { ...historyDetailFixture().events[0].subject, type: "unknown" },
          },
        ],
      }),
    ).toBeNull();
  });
  it("accepts baseline and explicit nullable fields without accepting omitted fields", () => {
    const page = historyPageFixture();
    Object.assign(page.items[0], {
      revision: 0,
      kind: "BASELINE",
      stackStatus: "BASELINE",
      eventCount: 0,
      undoEligible: false,
    });
    expect(parseHistoryPage(page)).not.toBeNull();
    Reflect.deleteProperty(page.items[0], "targetChangeSetId");
    expect(parseHistoryPage(page)).toBeNull();
  });
  it.each(["status", "operation"])("rejects unknown receipt %s", (field) => {
    expect(parseHistoryRangeReceipt({ ...historyReceiptFixture(), [field]: "FUTURE" })).toBeNull();
  });
  it("rejects malformed partial results instead of implying success", () => {
    const receipt = historyReceiptFixture();
    expect(parseHistoryRangeReceipt({ ...receipt, completedCount: 2 })).toBeNull();
    expect(parseHistoryRangeReceipt({ ...receipt, status: "COMPLETED" })).toBeNull();
    expect(
      parseHistoryRangeReceipt({
        ...receipt,
        items: [receipt.items[1], receipt.items[0], receipt.items[2]],
      }),
    ).toBeNull();
    expect(
      parseHistoryRangeReceipt({
        ...receipt,
        items: [{ ...receipt.items[0], controlChangeSetId: null }, ...receipt.items.slice(1)],
      }),
    ).toBeNull();
    expect(
      parseHistoryRangeReceipt({
        ...receipt,
        items: [{ ...receipt.items[0], resultingRevision: 9 }, ...receipt.items.slice(1)],
      }),
    ).toBeNull();
    expect(
      parseHistoryRangeReceipt({
        ...receipt,
        items: [
          receipt.items[0],
          { ...receipt.items[1], failureCode: "SQL_PRIVATE" },
          receipt.items[2],
        ],
      }),
    ).toBeNull();
  });
  it("rejects unsafe numeric revisions and strips additive transport fields", () => {
    expect(parseHistoryHead({ ...historyHeadFixture(), revision: 0.5 })).toBeNull();
    expect(
      parseHistoryHead({ ...historyHeadFixture(), revision: Number.MAX_SAFE_INTEGER + 1 }),
    ).toBeNull();
    expect(parseHistoryHead({ ...historyHeadFixture(), future: "allowed addition" })).toEqual(
      historyHeadFixture(),
    );
  });
});
