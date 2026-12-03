import {
  zCompareHistoryResponse,
  zGetHistoryBoundariesResponse,
  zGetHistoryDetailResponse,
  zGetHistoryHeadResponse,
  zGetHistoryRangeReceiptResponse,
  zListHistoryResponse,
} from "../../api/generated/zod.gen";
import { parseApiResponse } from "../../api/parse-response";
import { projectHistoricalChart } from "./history-chart-model";
import type { HistoryRangeItem, HistoryRangeReceipt } from "../../api/generated/types.gen";

export type {
  HistoryBoundaries,
  HistoryCompare,
  HistoryBoundary,
  HistoricalOrgChart,
  HistoryDiffChange,
  HistoryDiffValue,
  HistoryDetail,
  HistoryHead,
  HistoryPage,
  HistoryRangeReceipt,
  HistoryRangeRequest,
  HistorySummary,
} from "../../api/generated/types.gen";

export function parseHistoryBoundaries(value: unknown) {
  return parseApiResponse(zGetHistoryBoundariesResponse, value);
}

export function parseHistoryComparison(value: unknown) {
  const comparison = parseApiResponse(zCompareHistoryResponse, value);
  if (!comparison) return null;
  try {
    projectHistoricalChart(comparison.fromChart);
    projectHistoricalChart(comparison.toChart);
    return comparison;
  } catch {
    return null;
  }
}

export function parseHistoryPage(value: unknown) {
  return parseApiResponse(zListHistoryResponse, value);
}

export function parseHistoryDetail(value: unknown) {
  return parseApiResponse(zGetHistoryDetailResponse, value);
}

export function parseHistoryHead(value: unknown) {
  return parseApiResponse(zGetHistoryHeadResponse, value);
}

export function parseHistoryRangeReceipt(value: unknown): HistoryRangeReceipt | null {
  const receipt = parseApiResponse(zGetHistoryRangeReceiptResponse, value);
  return receipt && consistentRange(receipt) ? receipt : null;
}

// A durable range is a completed prefix, at most one failed/stale item, then
// unstarted work. Validate the relationship as well as the generated field types.
function consistentRange(receipt: HistoryRangeReceipt): boolean {
  const completed = receipt.items.filter((item) => item.status === "COMPLETED").length;
  const unstarted = receipt.items.filter((item) => item.status === "UNSTARTED").length;
  const failed = receipt.items.length - completed - unstarted;
  const status = failed
    ? receipt.items[completed]?.status
    : unstarted
      ? "IN_PROGRESS"
      : "COMPLETED";
  if (
    receipt.completedCount !== completed ||
    receipt.failedCount !== failed ||
    receipt.unstartedCount !== unstarted ||
    receipt.status !== status
  )
    return false;
  const targets = new Set(receipt.items.map((item) => item.targetChangeSetId.toLowerCase()));
  if (targets.size !== receipt.items.length) return false;
  for (const [index, item] of receipt.items.entries()) {
    const expectedStatus =
      index < completed ? "COMPLETED" : index < completed + failed ? receipt.status : "UNSTARTED";
    if (
      item.index !== index ||
      item.status !== expectedStatus ||
      !consistentItem(item, receipt.expectedRevision)
    )
      return false;
  }
  return true;
}

function consistentItem(item: HistoryRangeItem, expectedRevision: number): boolean {
  if (item.status === "COMPLETED") {
    return (
      item.controlChangeSetId !== null &&
      item.resultingRevision === expectedRevision + item.index + 1 &&
      item.failureCode === null &&
      item.failureMessage === null
    );
  }
  if (item.controlChangeSetId !== null || item.resultingRevision !== null) return false;
  if (item.status === "UNSTARTED") return item.failureCode === null && item.failureMessage === null;
  return (
    item.failureCode !== null &&
    Boolean(item.failureMessage) &&
    (item.status === "STALE") === (item.failureCode === "HISTORY_CHANGED")
  );
}
