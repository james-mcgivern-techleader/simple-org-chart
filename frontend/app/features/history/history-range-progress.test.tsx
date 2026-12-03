import { screen } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";
import { renderWithTheme } from "../../test/render";
import { HistoryRangeProgress } from "./history-range-progress";
import { historyReceiptFixture } from "./test-support";

describe("range progress", () => {
  it.each(["FAILED", "STALE", "COMPLETED"] as const)(
    "reports durable %s item states without implying rollback",
    (status) => {
      const receipt = historyReceiptFixture();
      receipt.status = status;
      if (status === "STALE") {
        receipt.items[1].status = "STALE";
        receipt.items[1].failureCode = "HISTORY_CHANGED";
        receipt.items[1].failureMessage = "The organisation changed between items.";
      }
      if (status === "COMPLETED") {
        receipt.completedCount = 3;
        receipt.failedCount = 0;
        receipt.unstartedCount = 0;
        receipt.items = receipt.items.map((item, index) => ({
          ...item,
          status: "COMPLETED",
          controlChangeSetId: receipt.items[0].controlChangeSetId,
          resultingRevision: 4 + index,
          failureCode: null,
          failureMessage: null,
        }));
      }
      renderWithTheme(
        <HistoryRangeProgress
          receipt={receipt}
          pending={null}
          busy={false}
          message={null}
          storageWarning={false}
          entries={[]}
          onRecover={vi.fn()}
          onRetrieve={vi.fn()}
        />,
      );
      expect(screen.getByRole("status")).toHaveTextContent(
        `${receipt.completedCount} completed, ${receipt.failedCount} failed, ${receipt.unstartedCount} unstarted`,
      );
      expect(screen.getAllByRole("listitem")).toHaveLength(3);
      if (status !== "COMPLETED")
        expect(screen.getByText(/Completed changes remain committed/)).toBeInTheDocument();
    },
  );
});
