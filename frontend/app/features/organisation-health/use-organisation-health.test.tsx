import { act, renderHook, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";

import type { ApiRequest, ApiRequestResult } from "../../auth/session";
import { useOrganisationHealth } from "./use-organisation-health";

const { request } = vi.hoisted(() => ({ request: vi.fn<ApiRequest>() }));

vi.mock("../../auth/session-context", () => ({
  useSession: () => ({ request }),
}));

function health(totalPeople: number) {
  return {
    overview: {
      totalPeople,
      totalPositions: totalPeople,
      occupiedPositions: totalPeople,
      vacantPositions: 0,
      vacancyRate: 0,
      contractorCount: 0,
      totalTeams: 0,
      teamSizes: [],
      structure: {
        managerCount: 0,
        averageManagerSpan: 0,
        maximumManagerSpan: 0,
        averageReportingDepth: 0,
        maximumReportingDepth: 0,
      },
    },
  };
}

function jsonResult(payload: unknown, status = 200): ApiRequestResult {
  return {
    kind: "success",
    response: new Response(JSON.stringify(payload), { status }),
  };
}

function deferred<T>(): { promise: Promise<T>; resolve: (value: T) => void } {
  let resolve!: (value: T) => void;
  const promise = new Promise<T>((nextResolve) => {
    resolve = nextResolve;
  });
  return { promise, resolve };
}

describe("useOrganisationHealth", () => {
  beforeEach(() => {
    request.mockReset();
  });

  it("starts loading and transitions atomically to loaded", async () => {
    const pending = deferred<ApiRequestResult>();
    request.mockReturnValue(pending.promise);

    const { result } = renderHook(() => useOrganisationHealth());
    expect(result.current.state).toEqual({ status: "loading" });

    pending.resolve(jsonResult(health(4)));
    await waitFor(() =>
      expect(result.current.state).toEqual({ status: "loaded", health: health(4) }),
    );
  });

  it("transitions to a safe error state", async () => {
    request.mockResolvedValue({ kind: "access-denied" });

    const { result } = renderHook(() => useOrganisationHealth());

    await waitFor(() => expect(result.current.state).toEqual({ status: "error" }));
  });

  it("clears loaded data immediately and starts a fresh request on retry", async () => {
    const retry = deferred<ApiRequestResult>();
    request.mockResolvedValueOnce(jsonResult(health(2))).mockReturnValueOnce(retry.promise);
    const { result } = renderHook(() => useOrganisationHealth());
    await waitFor(() => expect(result.current.state.status).toBe("loaded"));

    act(() => result.current.retry());

    expect(result.current.state).toEqual({ status: "loading" });
    expect(request).toHaveBeenCalledTimes(2);
    retry.resolve(jsonResult(health(3)));
    await waitFor(() =>
      expect(result.current.state).toEqual({ status: "loaded", health: health(3) }),
    );
  });

  it("aborts the active request on unmount", () => {
    request.mockImplementation(
      (_input, init) =>
        new Promise<ApiRequestResult>((_resolve, reject) => {
          init?.signal?.addEventListener("abort", () =>
            reject(new DOMException("Aborted", "AbortError")),
          );
        }),
    );

    const { unmount } = renderHook(() => useOrganisationHealth());
    const signal = request.mock.calls[0]?.[1]?.signal;

    expect(signal).toBeInstanceOf(AbortSignal);
    expect(signal?.aborted).toBe(false);
    unmount();
    expect(signal?.aborted).toBe(true);
  });

  it("does not let a late older generation replace a retried result", async () => {
    const older = deferred<ApiRequestResult>();
    const newer = deferred<ApiRequestResult>();
    request.mockReturnValueOnce(older.promise).mockReturnValueOnce(newer.promise);
    const { result } = renderHook(() => useOrganisationHealth());

    act(() => result.current.retry());
    newer.resolve(jsonResult(health(9)));
    await waitFor(() =>
      expect(result.current.state).toEqual({ status: "loaded", health: health(9) }),
    );

    older.resolve(jsonResult(health(1)));
    await act(async () => {
      await older.promise;
    });
    expect(result.current.state).toEqual({ status: "loaded", health: health(9) });
  });
});
