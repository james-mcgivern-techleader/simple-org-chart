import { act, renderHook, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";

import type { ApiRequest, ApiRequestResult } from "../../auth/session";
import { useTeams } from "./use-teams";

const { request } = vi.hoisted(() => ({
  request: vi.fn<ApiRequest>(),
}));

vi.mock("../../auth/session-context", () => ({
  useSession: () => ({ request }),
}));

const analytics = { id: "team-1", name: "Analytics", colour: "#ffffff" };
const platform = { id: "team-2", name: "Platform", colour: "#123456" };

function jsonResult(payload: unknown, status = 200): ApiRequestResult {
  return {
    kind: "success",
    response: new Response(JSON.stringify(payload), {
      status,
      headers: { "Content-Type": "application/json" },
    }),
  };
}

function deferred<T>(): {
  promise: Promise<T>;
  resolve: (value: T) => void;
} {
  let resolve!: (value: T) => void;
  const promise = new Promise<T>((nextResolve) => {
    resolve = nextResolve;
  });
  return { promise, resolve };
}

describe("useTeams", () => {
  beforeEach(() => {
    request.mockReset();
  });

  it("starts each hook instance in loading and sorts its successful result by name", async () => {
    const firstLoad = deferred<ApiRequestResult>();
    const secondLoad = deferred<ApiRequestResult>();
    request
      .mockReturnValueOnce(firstLoad.promise)
      .mockReturnValueOnce(secondLoad.promise);

    const first = renderHook(() => useTeams());
    const second = renderHook(() => useTeams());

    expect(first.result.current.state).toEqual({ status: "loading" });
    expect(second.result.current.state).toEqual({ status: "loading" });

    firstLoad.resolve(jsonResult([platform, analytics]));
    await waitFor(() => expect(first.result.current.state).toEqual({
      status: "loaded",
      teams: [analytics, platform],
    }));
    expect(second.result.current.state).toEqual({ status: "loading" });

    secondLoad.resolve(jsonResult([]));
    await waitFor(() => expect(second.result.current.state).toEqual({
      status: "loaded",
      teams: [],
    }));
  });

  it.each([
    ["failed request", { kind: "access-denied" } as ApiRequestResult],
    ["malformed response", jsonResult([{ ...platform, colour: "blue" }])],
  ])("moves to the safe error state after a %s", async (_label, response) => {
    request.mockResolvedValue(response);

    const { result } = renderHook(() => useTeams());

    await waitFor(() => expect(result.current.state).toEqual({ status: "error" }));
  });

  it("aborts the list request when the hook unmounts", () => {
    request.mockReturnValue(deferred<ApiRequestResult>().promise);

    const { unmount } = renderHook(() => useTeams());
    const signal = request.mock.calls[0]?.[1]?.signal;

    expect(signal).toBeInstanceOf(AbortSignal);
    expect(signal?.aborted).toBe(false);
    unmount();
    expect(signal?.aborted).toBe(true);
  });

  it("adds a successfully created team and preserves name ordering", async () => {
    const customerSuccess = { id: "team-3", name: "Customer Success", colour: "#abcdef" };
    request
      .mockResolvedValueOnce(jsonResult([platform, analytics]))
      .mockResolvedValueOnce(jsonResult(customerSuccess, 201));
    const { result } = renderHook(() => useTeams());
    await waitFor(() => expect(result.current.state.status).toBe("loaded"));

    let saved = false;
    await act(async () => {
      saved = await result.current.create({ name: customerSuccess.name, colour: customerSuccess.colour });
    });

    expect(saved).toBe(true);
    expect(result.current.state).toEqual({
      status: "loaded",
      teams: [analytics, customerSuccess, platform],
    });
  });

  it("reconciles a successfully updated team by id and re-sorts the list", async () => {
    const renamedPlatform = { ...platform, name: "Core Platform" };
    request
      .mockResolvedValueOnce(jsonResult([platform, analytics]))
      .mockResolvedValueOnce(jsonResult(renamedPlatform));
    const { result } = renderHook(() => useTeams());
    await waitFor(() => expect(result.current.state.status).toBe("loaded"));

    let saved = false;
    await act(async () => {
      saved = await result.current.update(platform.id, {
        name: renamedPlatform.name,
        colour: renamedPlatform.colour,
      });
    });

    expect(saved).toBe(true);
    expect(result.current.state).toEqual({
      status: "loaded",
      teams: [analytics, renamedPlatform],
    });
  });

  it("returns false and preserves the loaded list when a mutation fails", async () => {
    request
      .mockResolvedValueOnce(jsonResult([platform, analytics]))
      .mockResolvedValueOnce({ kind: "access-denied" });
    const { result } = renderHook(() => useTeams());
    await waitFor(() => expect(result.current.state).toEqual({
      status: "loaded",
      teams: [analytics, platform],
    }));

    let saved = true;
    await act(async () => {
      saved = await result.current.create({ name: "Operations", colour: "#654321" });
    });

    expect(saved).toBe(false);
    expect(result.current.state).toEqual({
      status: "loaded",
      teams: [analytics, platform],
    });
  });

  it("does not let an older update overwrite a newer update for the same team", async () => {
    const olderUpdate = deferred<ApiRequestResult>();
    const newerUpdate = deferred<ApiRequestResult>();
    request
      .mockResolvedValueOnce(jsonResult([platform]))
      .mockReturnValueOnce(olderUpdate.promise)
      .mockReturnValueOnce(newerUpdate.promise);
    const { result } = renderHook(() => useTeams());
    await waitFor(() => expect(result.current.state.status).toBe("loaded"));

    let olderPromise!: Promise<boolean>;
    let newerPromise!: Promise<boolean>;
    act(() => {
      olderPromise = result.current.update(platform.id, { name: "Old name", colour: platform.colour });
      newerPromise = result.current.update(platform.id, { name: "Newest name", colour: platform.colour });
    });
    newerUpdate.resolve(jsonResult({ ...platform, name: "Newest name" }));
    await act(async () => {
      await newerPromise;
    });
    olderUpdate.resolve(jsonResult({ ...platform, name: "Old name" }));
    await act(async () => {
      await olderPromise;
    });

    expect(result.current.state).toEqual({
      status: "loaded",
      teams: [{ ...platform, name: "Newest name" }],
    });
  });
});
