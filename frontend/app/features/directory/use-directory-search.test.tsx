import { act, renderHook } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

import type { ApiRequestResult } from "../../auth/session";
import { useDirectorySearch } from "./use-directory-search";

const session = vi.hoisted(() => ({ request: vi.fn() }));

vi.mock("../../auth/session-context", () => ({
  useSession: () => ({ request: session.request }),
}));

const emptyPage = { people: [], page: 0, size: 25, totalElements: 0, totalPages: 0 };

function jsonResult(payload: unknown, status = 200): ApiRequestResult {
  return {
    kind: "success",
    response: new Response(JSON.stringify(payload), {
      status,
      headers: { "Content-Type": "application/json" },
    }),
  };
}

function deferred<T>(): { promise: Promise<T>; resolve: (value: T) => void } {
  let resolve!: (value: T) => void;
  const promise = new Promise<T>((resolver) => {
    resolve = resolver;
  });
  return { promise, resolve };
}

describe("useDirectorySearch", () => {
  beforeEach(() => {
    vi.useFakeTimers();
    session.request.mockReset();
  });

  afterEach(() => {
    vi.useRealTimers();
  });

  it("browses an empty query immediately and keeps an empty result loaded", async () => {
    session.request.mockResolvedValue(jsonResult(emptyPage));

    const { result, rerender } = renderHook(
      ({ query, page }) => useDirectorySearch({ query, page, size: 25 }),
      { initialProps: { query: "", page: 0 } },
    );

    await act(async () => vi.advanceTimersByTimeAsync(0));
    expect(result.current.state).toEqual({ status: "loaded", page: emptyPage });
    expect(session.request).toHaveBeenCalledOnce();

    rerender({ query: "", page: 0 });
    await act(async () => Promise.resolve());
    expect(session.request).toHaveBeenCalledOnce();
  });

  it("debounces query changes and requests the latest query", async () => {
    session.request.mockResolvedValue(jsonResult(emptyPage));
    const { result, rerender } = renderHook(
      ({ query }) => useDirectorySearch({ query, page: 0, size: 25 }),
      { initialProps: { query: "Ada" } },
    );

    expect(result.current.state).toEqual({ status: "loading" });
    expect(session.request).not.toHaveBeenCalled();
    rerender({ query: "Ada Lovelace" });
    await act(async () => vi.advanceTimersByTimeAsync(299));
    expect(session.request).not.toHaveBeenCalled();
    await act(async () => vi.advanceTimersByTimeAsync(1));

    expect(session.request).toHaveBeenCalledOnce();
    expect(session.request.mock.calls[0][0]).toContain("query=Ada+Lovelace");
  });

  it("does not request the old query when a query change also resets the page", async () => {
    session.request.mockResolvedValue(jsonResult({ ...emptyPage, page: 3 }));
    const rendered = renderHook(
      ({ query, page }) => useDirectorySearch({ query, page, size: 25 }),
      { initialProps: { query: "Ada", page: 3 } },
    );

    await act(async () => vi.advanceTimersByTimeAsync(300));
    expect(session.request).toHaveBeenCalledOnce();
    expect(session.request.mock.calls[0][0]).toContain("query=Ada&page=3");

    rendered.rerender({ query: "Grace", page: 0 });
    expect(session.request).toHaveBeenCalledOnce();
    await act(async () => vi.advanceTimersByTimeAsync(299));
    expect(session.request).toHaveBeenCalledOnce();
    await act(async () => vi.advanceTimersByTimeAsync(1));
    expect(session.request).toHaveBeenCalledTimes(2);
    expect(session.request.mock.calls[1][0]).toContain("query=Grace&page=0");
  });

  it("aborts superseded work and never replaces newer data with an older response", async () => {
    const older = deferred<ApiRequestResult>();
    const newer = deferred<ApiRequestResult>();
    session.request.mockImplementation((input: RequestInfo | URL) =>
      input.toString().includes("Alpha") ? older.promise : newer.promise,
    );
    const rendered = renderHook(({ query }) => useDirectorySearch({ query, page: 0, size: 25 }), {
      initialProps: { query: "Alpha" },
    });

    await act(async () => vi.advanceTimersByTimeAsync(300));
    const olderSignal = session.request.mock.calls[0][1]?.signal;
    rendered.rerender({ query: "Beta" });
    expect(olderSignal?.aborted).toBe(true);
    await act(async () => vi.advanceTimersByTimeAsync(300));
    await act(async () => newer.resolve(jsonResult(emptyPage)));
    expect(rendered.result.current.state).toEqual({ status: "loaded", page: emptyPage });

    await act(async () =>
      older.resolve(jsonResult({ ...emptyPage, totalElements: 1, totalPages: 1, people: [] })),
    );
    expect(rendered.result.current.state).toEqual({ status: "loaded", page: emptyPage });
  });

  it("retries the same query safely after a failure", async () => {
    session.request
      .mockResolvedValueOnce(jsonResult({}, 503))
      .mockResolvedValueOnce(jsonResult(emptyPage));
    const { result } = renderHook(() => useDirectorySearch({ query: "Ada", page: 0, size: 25 }));

    await act(async () => vi.advanceTimersByTimeAsync(300));
    expect(result.current.state).toEqual({ status: "error" });
    act(() => result.current.retry());
    expect(result.current.state).toEqual({ status: "loading" });
    await act(async () => Promise.resolve());
    expect(result.current.state).toEqual({ status: "loaded", page: emptyPage });
    expect(session.request).toHaveBeenCalledTimes(2);
    expect(session.request.mock.calls[1][0]).toContain("query=Ada");
  });
});
