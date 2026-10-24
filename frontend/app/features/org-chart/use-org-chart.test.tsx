import { act, renderHook, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";

import type { ApiRequest, ApiRequestResult } from "../../auth/session";
import { useOrgChart } from "./use-org-chart";

const { request } = vi.hoisted(() => ({
  request: vi.fn<ApiRequest>(),
}));

vi.mock("../../auth/session-context", () => ({
  useSession: () => ({ request }),
}));

const root = {
  id: "root-1",
  fullName: "Grace Hopper",
  email: "grace@example.com",
  supplierName: "External Partners Ltd",
  managerId: null,
  team: { id: "team-platform", name: "Platform", colour: "#123456" },
  jobRole: { id: "role-director", name: "Director" },
  roles: ["USER"],
  reports: [],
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

describe("useOrgChart", () => {
  beforeEach(() => {
    request.mockReset();
  });

  it("starts in loading and exposes the validated full forest", async () => {
    const load = deferred<ApiRequestResult>();
    request.mockReturnValue(load.promise);

    const { result } = renderHook(() => useOrgChart(null));

    expect(result.current).toEqual({ status: "loading" });
    load.resolve(jsonResult([root]));
    await waitFor(() => expect(result.current).toEqual({ status: "loaded", roots: [root] }));
  });

  it.each([
    ["request failure", { kind: "access-denied" } as ApiRequestResult],
    ["malformed response", jsonResult([{ ...root, managerId: "external-manager" }])],
  ])("moves to the safe error state after a %s", async (_label, response) => {
    request.mockResolvedValue(response);

    const { result } = renderHook(() => useOrgChart(null));

    await waitFor(() => expect(result.current).toEqual({ status: "error" }));
  });

  it("aborts the request and ignores its completion after unmount", async () => {
    const load = deferred<ApiRequestResult>();
    request.mockReturnValue(load.promise);
    const view = renderHook(() => useOrgChart(null));
    const signal = request.mock.calls[0]?.[1]?.signal;

    expect(signal).toBeInstanceOf(AbortSignal);
    expect(signal?.aborted).toBe(false);
    view.unmount();
    expect(signal?.aborted).toBe(true);

    await act(async () => load.resolve(jsonResult([root])));
    expect(signal?.aborted).toBe(true);
  });

  it("requests the full forest only when there is no focused ID", async () => {
    request.mockResolvedValue(jsonResult([root]));

    const { result } = renderHook(() => useOrgChart(null));

    expect(request).toHaveBeenCalledWith("/api/org-chart", expect.objectContaining({ method: "GET" }));
    expect(request).not.toHaveBeenCalledWith(expect.stringContaining("/focused/"), expect.anything());
    await waitFor(() => expect(result.current).toEqual({ status: "loaded", roots: [root] }));
  });

  it("requests only the encoded focused tree for a present ID", async () => {
    request.mockResolvedValue(jsonResult(root));

    const { result } = renderHook(() => useOrgChart("user/id ?"));

    expect(request).toHaveBeenCalledWith(
      "/api/org-chart/focused/user%2Fid%20%3F",
      expect.objectContaining({ method: "GET" }),
    );
    expect(request).not.toHaveBeenCalledWith("/api/org-chart", expect.anything());
    await waitFor(() => expect(result.current).toEqual({ status: "loaded", roots: [root] }));
  });

  it("aborts and restarts requests when the committed focused ID changes", async () => {
    const fullLoad = deferred<ApiRequestResult>();
    const focusedLoad = deferred<ApiRequestResult>();
    const resetLoad = deferred<ApiRequestResult>();
    request
      .mockReturnValueOnce(fullLoad.promise)
      .mockReturnValueOnce(focusedLoad.promise)
      .mockReturnValueOnce(resetLoad.promise);

    const initialProps: { focusedUserId: string | null } = { focusedUserId: null };
    const { rerender, result } = renderHook(
      ({ focusedUserId }: { focusedUserId: string | null }) => useOrgChart(focusedUserId),
      { initialProps },
    );
    const fullSignal = request.mock.calls[0]?.[1]?.signal;

    rerender({ focusedUserId: "root-1" });
    const focusedSignal = request.mock.calls[1]?.[1]?.signal;
    rerender({ focusedUserId: null });

    expect(fullSignal?.aborted).toBe(true);
    expect(focusedSignal?.aborted).toBe(true);
    expect(request).toHaveBeenNthCalledWith(1, "/api/org-chart", expect.objectContaining({ method: "GET" }));
    expect(request).toHaveBeenNthCalledWith(2, "/api/org-chart/focused/root-1", expect.objectContaining({ method: "GET" }));
    expect(request).toHaveBeenNthCalledWith(3, "/api/org-chart", expect.objectContaining({ method: "GET" }));

    resetLoad.resolve(jsonResult([root]));
    await waitFor(() => expect(result.current).toEqual({ status: "loaded", roots: [root] }));
  });

  it("ignores a stale focused completion after Reset", async () => {
    const focusedLoad = deferred<ApiRequestResult>();
    const resetLoad = deferred<ApiRequestResult>();
    request.mockReturnValueOnce(focusedLoad.promise).mockReturnValueOnce(resetLoad.promise);

    const initialProps: { focusedUserId: string | null } = { focusedUserId: "root-1" };
    const { rerender, result } = renderHook(
      ({ focusedUserId }: { focusedUserId: string | null }) => useOrgChart(focusedUserId),
      { initialProps },
    );

    rerender({ focusedUserId: null });
    await act(async () => focusedLoad.resolve(jsonResult(root)));
    expect(result.current).toEqual({ status: "loading" });

    resetLoad.resolve(jsonResult([root]));
    await waitFor(() => expect(result.current).toEqual({ status: "loaded", roots: [root] }));
  });

  it("waits for a fresh full response when Reset interrupts focus after a previous full load", async () => {
    const focusedLoad = deferred<ApiRequestResult>();
    const resetLoad = deferred<ApiRequestResult>();
    request.mockResolvedValueOnce(jsonResult([root]))
      .mockReturnValueOnce(focusedLoad.promise)
      .mockReturnValueOnce(resetLoad.promise);
    const initialProps: { focusedUserId: string | null } = { focusedUserId: null };
    const { result, rerender } = renderHook(
      ({ focusedUserId }: { focusedUserId: string | null }) => useOrgChart(focusedUserId),
      { initialProps },
    );
    await waitFor(() => expect(result.current.status).toBe("loaded"));
    rerender({ focusedUserId: "root-1" });
    expect(result.current).toEqual({ status: "loading" });
    rerender({ focusedUserId: null });
    expect(result.current).toEqual({ status: "loading" });
    await act(async () => focusedLoad.resolve(jsonResult(root)));
    expect(result.current).toEqual({ status: "loading" });
    const freshRoot = { ...root, fullName: "Updated name" };
    await act(async () => resetLoad.resolve(jsonResult([freshRoot])));
    expect(result.current).toEqual({ status: "loaded", roots: [freshRoot] });
  });

  it("starts a fresh loading state when the same focused user is submitted again after failure", async () => {
    const retry = deferred<ApiRequestResult>();
    request.mockResolvedValueOnce(jsonResult({}, 500)).mockReturnValueOnce(retry.promise);
    const { result, rerender } = renderHook(
      ({ submission }) => useOrgChart("root-1", submission),
      { initialProps: { submission: 0 } },
    );
    await waitFor(() => expect(result.current).toEqual({ status: "error" }));

    rerender({ submission: 1 });

    expect(result.current).toEqual({ status: "loading" });
    await act(async () => retry.resolve(jsonResult(root)));
    expect(result.current).toEqual({ status: "loaded", roots: [root] });
  });

  it("aborts and ignores an older submission of the same focused user", async () => {
    const previous = deferred<ApiRequestResult>();
    const retry = deferred<ApiRequestResult>();
    request.mockReturnValueOnce(previous.promise).mockReturnValueOnce(retry.promise);
    const { result, rerender } = renderHook(
      ({ submission }) => useOrgChart("root-1", submission),
      { initialProps: { submission: 0 } },
    );
    const previousSignal = request.mock.calls[0]?.[1]?.signal;

    rerender({ submission: 1 });

    expect(previousSignal?.aborted).toBe(true);
    await act(async () => previous.resolve(jsonResult(root)));
    expect(result.current).toEqual({ status: "loading" });
    const freshRoot = { ...root, fullName: "Updated name" };
    await act(async () => retry.resolve(jsonResult(freshRoot)));
    expect(result.current).toEqual({ status: "loaded", roots: [freshRoot] });
  });

  it.each([
    ["400 response", jsonResult({}, 400)],
    ["404 response", jsonResult({}, 404)],
    ["409 response", jsonResult({}, 409)],
    ["invalid JSON", { kind: "success", response: new Response("invalid json") } as ApiRequestResult],
    ["malformed tree", jsonResult({ ...root, managerId: "external-manager" })],
  ])("moves to the safe error state after a focused %s", async (_label, response) => {
    request.mockResolvedValue(response);

    const { result } = renderHook(() => useOrgChart("root-1"));

    await waitFor(() => expect(result.current).toEqual({ status: "error" }));
  });
});
