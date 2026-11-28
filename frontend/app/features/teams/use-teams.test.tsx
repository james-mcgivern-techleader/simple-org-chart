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

const analytics = {
  id: "0199aabb-5678-7abc-8def-0123456789a1",
  name: "Analytics",
  colour: "#ffffff",
  teamSize: 3,
};
const platform = {
  id: "0199aabb-5678-7abc-8def-0123456789a2",
  name: "Platform",
  colour: "#123456",
  teamSize: 0,
};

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
    request.mockReturnValueOnce(firstLoad.promise).mockReturnValueOnce(secondLoad.promise);

    const first = renderHook(() => useTeams());
    const second = renderHook(() => useTeams());

    expect(first.result.current.state).toEqual({ status: "loading" });
    expect(second.result.current.state).toEqual({ status: "loading" });

    firstLoad.resolve(jsonResult([platform, analytics]));
    await waitFor(() =>
      expect(first.result.current.state).toEqual({
        status: "loaded",
        teams: [analytics, platform],
      }),
    );
    expect(second.result.current.state).toEqual({ status: "loading" });

    secondLoad.resolve(jsonResult([]));
    await waitFor(() =>
      expect(second.result.current.state).toEqual({
        status: "loaded",
        teams: [],
      }),
    );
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
    const customerSuccess = {
      id: "0199aabb-5678-7abc-8def-0123456789a3",
      name: "Customer Success",
      colour: "#abcdef",
    };
    request
      .mockResolvedValueOnce(jsonResult([platform, analytics]))
      .mockResolvedValueOnce(jsonResult(customerSuccess, 201));
    const { result } = renderHook(() => useTeams());
    await waitFor(() => expect(result.current.state.status).toBe("loaded"));

    let saved = false;
    await act(async () => {
      saved = await result.current.create({
        name: customerSuccess.name,
        colour: customerSuccess.colour,
      });
    });

    expect(saved).toBe(true);
    expect(result.current.state).toEqual({
      status: "loaded",
      teams: [analytics, { ...customerSuccess, teamSize: 0 }, platform],
    });
  });

  it("reconciles a successfully updated team by id and re-sorts the list", async () => {
    const renamedAnalytics = {
      id: analytics.id,
      name: "Core Analytics",
      colour: analytics.colour,
    };
    request
      .mockResolvedValueOnce(jsonResult([platform, analytics]))
      .mockResolvedValueOnce(jsonResult(renamedAnalytics));
    const { result } = renderHook(() => useTeams());
    await waitFor(() => expect(result.current.state.status).toBe("loaded"));

    let saved = false;
    await act(async () => {
      saved = await result.current.update(analytics.id, {
        name: renamedAnalytics.name,
        colour: renamedAnalytics.colour,
      });
    });

    expect(saved).toBe(true);
    expect(result.current.state).toEqual({
      status: "loaded",
      teams: [{ ...renamedAnalytics, teamSize: analytics.teamSize }, platform],
    });
  });

  it("returns false and preserves the loaded list when a mutation fails", async () => {
    request
      .mockResolvedValueOnce(jsonResult([platform, analytics]))
      .mockResolvedValueOnce({ kind: "access-denied" });
    const { result } = renderHook(() => useTeams());
    await waitFor(() =>
      expect(result.current.state).toEqual({
        status: "loaded",
        teams: [analytics, platform],
      }),
    );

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
      olderPromise = result.current.update(platform.id, {
        name: "Old name",
        colour: platform.colour,
      });
      newerPromise = result.current.update(platform.id, {
        name: "Newest name",
        colour: platform.colour,
      });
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

  it("removes only a successfully deleted team", async () => {
    request
      .mockResolvedValueOnce(jsonResult([platform, analytics]))
      .mockResolvedValueOnce({ kind: "success", response: new Response(null, { status: 204 }) });
    const { result } = renderHook(() => useTeams());
    await waitFor(() => expect(result.current.state.status).toBe("loaded"));

    let outcome = "failure";
    await act(async () => {
      outcome = await result.current.remove(platform.id);
    });

    expect(outcome).toBe("deleted");
    expect(result.current.state).toEqual({ status: "loaded", teams: [analytics] });
  });

  it.each([
    [
      "in-use",
      jsonResult({ code: "TEAM_IN_USE", status: 409, message: "In use", path: "/api/teams" }, 409),
    ],
    ["failure", { kind: "access-denied" } as ApiRequestResult],
  ])("preserves the loaded collection after a %s delete outcome", async (expected, response) => {
    request
      .mockResolvedValueOnce(jsonResult([platform, analytics]))
      .mockResolvedValueOnce(response);
    const { result } = renderHook(() => useTeams());
    await waitFor(() => expect(result.current.state.status).toBe("loaded"));
    const loadedState = result.current.state;

    let outcome = "deleted";
    await act(async () => {
      outcome = await result.current.remove(platform.id);
    });

    expect(outcome).toBe(expected);
    expect(result.current.state).toBe(loadedState);
  });

  it("does not update state when deletion completes after unmount", async () => {
    const deletion = deferred<ApiRequestResult>();
    request.mockResolvedValueOnce(jsonResult([platform])).mockReturnValueOnce(deletion.promise);
    const { result, unmount } = renderHook(() => useTeams());
    await waitFor(() => expect(result.current.state.status).toBe("loaded"));

    let removePromise!: Promise<"deleted" | "in-use" | "failure">;
    act(() => {
      removePromise = result.current.remove(platform.id);
    });
    unmount();
    deletion.resolve({ kind: "success", response: new Response(null, { status: 204 }) });

    await act(async () => {
      await expect(removePromise).resolves.toBe("deleted");
    });
  });
});
