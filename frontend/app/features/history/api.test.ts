import { afterEach, describe, expect, it, vi } from "vitest";
import type { ApiRequest } from "../../auth/session";
import { apiRequest } from "../../auth/session";
import {
  loadHistory,
  loadHistoryDetail,
  loadHistoryHead,
  loadHistoryRangeReceipt,
  submitHistoryRange,
} from "./api";
import {
  historyDetailFixture,
  historyHeadFixture,
  historyIds,
  historyPageFixture,
  historyReceiptFixture,
} from "./test-support";

const requestFor = (value: unknown, status = 200): ApiRequest =>
  vi.fn(async () => ({ kind: "success" as const, response: Response.json(value, { status }) }));
afterEach(() => vi.unstubAllGlobals());

describe("history client", () => {
  it("loads each generated response with explicit no-store requests", async () => {
    for (const [path, fixture, invoke] of [
      ["/api/history?beforeRevision=3", historyPageFixture(), (r: ApiRequest) => loadHistory(r, 3)],
      [
        `/api/history/${historyIds.third}`,
        historyDetailFixture(),
        (r: ApiRequest) => loadHistoryDetail(r, historyIds.third),
      ],
      ["/api/history/head", historyHeadFixture(), (r: ApiRequest) => loadHistoryHead(r)],
      [
        `/api/history/ranges/${historyIds.receipt}`,
        historyReceiptFixture(),
        (r: ApiRequest) => loadHistoryRangeReceipt(r, historyIds.receipt),
      ],
    ] as const) {
      const request = requestFor(fixture);
      expect(await invoke(request)).toEqual({ status: "success", value: fixture });
      expect(request).toHaveBeenCalledWith(path, {
        method: "GET",
        cache: "no-store",
        headers: { Accept: "application/json" },
      });
    }
  });
  it("submits the exact reviewed range with its stable idempotency key", async () => {
    const receipt = historyReceiptFixture();
    const request = requestFor(receipt);
    const input = {
      expectedRevision: 3,
      targetChangeSetIds: [historyIds.third, historyIds.second, historyIds.first],
    };
    expect(await submitHistoryRange(request, "undo", input, historyIds.key)).toEqual({
      status: "success",
      value: receipt,
    });
    expect(request).toHaveBeenCalledWith("/api/history/undo-range", {
      method: "POST",
      cache: "no-store",
      headers: {
        Accept: "application/json",
        "Content-Type": "application/json",
        "Idempotency-Key": historyIds.key,
      },
      body: JSON.stringify(input),
    });
  });
  it("uses the shared session request for same-origin credentials and CSRF", async () => {
    const fetch = vi.fn().mockResolvedValue(Response.json(historyReceiptFixture()));
    vi.stubGlobal("fetch", fetch);
    const request: ApiRequest = (url, init) =>
      apiRequest(url, init, { headerName: "X-CSRF-TOKEN", token: "csrf-value" });
    await submitHistoryRange(
      request,
      "undo",
      {
        expectedRevision: 3,
        targetChangeSetIds: [historyIds.third, historyIds.second, historyIds.first],
      },
      historyIds.key,
    );
    const sent = fetch.mock.calls[0][0] as Request;
    expect(sent.credentials).toBe("same-origin");
    expect(sent.headers.get("X-CSRF-TOKEN")).toBe("csrf-value");
  });
  it.each(["anonymous", "access-denied"] as const)("preserves %s outcomes", async (kind) => {
    expect(await loadHistory(async () => ({ kind }))).toEqual({ status: kind });
  });
  it("parses standard errors but rejects mismatched or malformed envelopes", async () => {
    const error = {
      status: 409,
      code: "HISTORY_CONFLICT",
      message: "History changed",
      path: "/api/history/undo-range",
    };
    const input = { expectedRevision: 3, targetChangeSetIds: [historyIds.third] };
    expect(await submitHistoryRange(requestFor(error, 409), "undo", input, historyIds.key)).toEqual(
      { status: "rejected", error },
    );
    expect(
      await submitHistoryRange(
        requestFor({ ...error, status: 400 }, 409),
        "undo",
        input,
        historyIds.key,
      ),
    ).toEqual({ status: "indeterminate" });
    expect(await loadHistoryHead(requestFor({ ...error, status: 503 }, 503))).toEqual({
      status: "rejected",
      error: { ...error, status: 503 },
    });
  });
  it("treats uncertain writes as indeterminate without retrying", async () => {
    const input = { expectedRevision: 3, targetChangeSetIds: [historyIds.third] };
    for (const request of [
      vi.fn().mockRejectedValue(new Error("lost response")),
      requestFor({}, 200),
      requestFor({}, 503),
    ]) {
      expect(await submitHistoryRange(request, "undo", input, historyIds.key)).toEqual({
        status: "indeterminate",
      });
      expect(request).toHaveBeenCalledTimes(1);
    }
    expect(
      await submitHistoryRange(requestFor(historyReceiptFixture()), "redo", input, historyIds.key),
    ).toEqual({ status: "indeterminate" });
  });
  it("rejects invalid requests locally and malformed successful reads", async () => {
    const request = requestFor({});
    expect(
      await submitHistoryRange(
        request,
        "undo",
        { expectedRevision: 3, targetChangeSetIds: [] },
        historyIds.key,
      ),
    ).toEqual({ status: "invalid-request" });
    expect(
      await submitHistoryRange(
        request,
        "undo",
        { expectedRevision: 3, targetChangeSetIds: [historyIds.third] },
        "not-a-key",
      ),
    ).toEqual({ status: "invalid-request" });
    expect(await loadHistoryDetail(request, "bad/id")).toEqual({ status: "invalid-request" });
    expect(request).not.toHaveBeenCalled();
    expect(await loadHistoryHead(request)).toEqual({ status: "failure" });
  });
});
