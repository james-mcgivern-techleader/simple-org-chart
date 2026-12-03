import type { ApiError, HistoryRangeRequest } from "../../api/generated/types.gen";
import {
  zApiError,
  zGetHistoryDetailPath,
  zGetHistoryRangeReceiptPath,
  zImportIdempotencyKey,
  zListHistoryQuery,
  zUndoHistoryRangeBody,
} from "../../api/generated/zod.gen";
import { parseApiResponse } from "../../api/parse-response";
import type { ApiRequest } from "../../auth/session";
import {
  parseHistoryDetail,
  parseHistoryHead,
  parseHistoryPage,
  parseHistoryRangeReceipt,
} from "./model";

export type HistoryResult<T> =
  | { status: "success"; value: T }
  | { status: "anonymous" | "access-denied" | "invalid-request" | "failure" | "indeterminate" }
  | { status: "rejected"; error: ApiError };

export function loadHistory(request: ApiRequest, beforeRevision?: number) {
  if (!zListHistoryQuery.safeParse({ beforeRevision }).success) return invalidRequest();
  const query = beforeRevision === undefined ? "" : `?beforeRevision=${beforeRevision}`;
  return read(request, `/api/history${query}`, parseHistoryPage);
}

export function loadHistoryDetail(request: ApiRequest, id: string) {
  if (!zGetHistoryDetailPath.safeParse({ changeSetId: id }).success) return invalidRequest();
  return read(request, `/api/history/${id}`, parseHistoryDetail);
}

export function loadHistoryHead(request: ApiRequest) {
  return read(request, "/api/history/head", parseHistoryHead);
}

export function loadHistoryRangeReceipt(request: ApiRequest, id: string) {
  if (!zGetHistoryRangeReceiptPath.safeParse({ receiptId: id }).success) return invalidRequest();
  return read(request, `/api/history/ranges/${id}`, parseHistoryRangeReceipt);
}

export async function submitHistoryRange(
  request: ApiRequest,
  operation: "undo" | "redo",
  body: HistoryRangeRequest,
  idempotencyKey: string,
) {
  const parsed = zUndoHistoryRangeBody.safeParse(body);
  if (
    (operation !== "undo" && operation !== "redo") ||
    !parsed.success ||
    !zImportIdempotencyKey.safeParse(idempotencyKey).success
  )
    return invalidRequest();
  return send(
    request,
    `/api/history/${operation}-range`,
    {
      method: "POST",
      cache: "no-store",
      headers: {
        Accept: "application/json",
        "Content-Type": "application/json",
        "Idempotency-Key": idempotencyKey,
      },
      body: JSON.stringify(parsed.data),
    },
    (value) => {
      const receipt = parseHistoryRangeReceipt(value);
      return receipt &&
        receipt.operation === operation.toUpperCase() &&
        receipt.expectedRevision === parsed.data.expectedRevision &&
        receipt.items.length === parsed.data.targetChangeSetIds.length &&
        receipt.items.every(
          (item, index) =>
            item.targetChangeSetId.toLowerCase() ===
            parsed.data.targetChangeSetIds[index].toLowerCase(),
        )
        ? receipt
        : null;
    },
    true,
  );
}

function invalidRequest() {
  return Promise.resolve({ status: "invalid-request" as const });
}

function read<T>(request: ApiRequest, path: string, parse: (value: unknown) => T | null) {
  return send(
    request,
    path,
    { method: "GET", cache: "no-store", headers: { Accept: "application/json" } },
    parse,
    false,
  );
}

async function send<T>(
  request: ApiRequest,
  path: string,
  init: RequestInit,
  parse: (value: unknown) => T | null,
  mutation: boolean,
): Promise<HistoryResult<T>> {
  const uncertain = { status: mutation ? "indeterminate" : "failure" } as const;
  try {
    const result = await request(path, init);
    if (result.kind !== "success") return { status: result.kind };
    const { response } = result;
    const value: unknown = await response.json();
    if (response.status === 200) {
      const parsed = parse(value);
      return parsed === null ? uncertain : { status: "success", value: parsed };
    }
    // A server error cannot prove whether a range committed before its response failed.
    if (mutation && response.status >= 500) return uncertain;
    const error = parseApiResponse(zApiError, value);
    return error?.status === response.status ? { status: "rejected", error } : uncertain;
  } catch {
    return uncertain;
  }
}
