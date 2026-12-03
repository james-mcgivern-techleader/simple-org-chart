import { describe, expect, it } from "vitest";
import { selectableHistory } from "./history-selection";
import { ledgerFixture, redoLedgerFixture } from "./history-ui-test-support";

describe("selectable history", () => {
  it("limits a contiguous range to 100 and anchors it to server eligibility", () => {
    const page = ledgerFixture();
    page.items = Array.from({ length: 101 }, (_, i) => ({
      ...page.items[0],
      id: `item-${101 - i}`,
      revision: 101 - i,
      undoEligible: i === 0,
    }));
    page.head.activeChangeSetId = "item-101";
    page.head.undoDepth = 101;
    expect(selectableHistory(page, "undo").map((item) => item.revision)).toHaveLength(100);
    expect(selectableHistory(page, "undo").at(-1)?.revision).toBe(2);
    page.items[0].undoEligible = false;
    expect(selectableHistory(page, "undo")).toEqual([]);
  });
  it("ignores control and abandoned rows and waits for a paginated redo head", () => {
    const page = redoLedgerFixture();
    page.items = page.items.slice(0, 2);
    expect(selectableHistory(page, "redo")).toEqual([]);
    const complete = redoLedgerFixture();
    complete.items.splice(
      1,
      0,
      { ...complete.items[0], id: "abandoned", revision: 4, stackStatus: "ABANDONED" },
      { ...complete.items[0], id: "control", kind: "UNDO", revision: 6, stackStatus: "CONTROL" },
    );
    expect(selectableHistory(complete, "redo").map((item) => item.revision)).toEqual([1, 2, 3]);
  });
});
