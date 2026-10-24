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
  reportCount: 0,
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

    expect(request).toHaveBeenCalledWith("/api/org-chart/default", expect.objectContaining({ method: "GET" }));
    expect(request).not.toHaveBeenCalledWith(expect.stringContaining("/focused-"), expect.anything());
    await waitFor(() => expect(result.current).toEqual({ status: "loaded", roots: [root] }));
  });

  it("requests the complete forest when full-org mode is enabled", async () => {
    request.mockResolvedValue(jsonResult([root]));

    const { result } = renderHook(() => useOrgChart(null, 0, true, true));

    expect(request).toHaveBeenCalledWith("/api/org-chart", expect.objectContaining({ method: "GET" }));
    expect(request).not.toHaveBeenCalledWith("/api/org-chart/default", expect.anything());
    await waitFor(() => expect(result.current).toEqual({ status: "loaded", roots: [root] }));
  });

  it("moves to the safe error state when the complete forest fails", async () => {
    request.mockResolvedValue(jsonResult({}, 500));

    const { result } = renderHook(() => useOrgChart(null, 0, true, true));

    await waitFor(() => expect(result.current).toEqual({ status: "error" }));
  });

  it("ignores a stale default completion after switching to full-org mode", async () => {
    const defaultLoad = deferred<ApiRequestResult>();
    const fullLoad = deferred<ApiRequestResult>();
    request.mockReturnValueOnce(defaultLoad.promise).mockReturnValueOnce(fullLoad.promise);
    const { rerender, result } = renderHook(
      ({ fullOrg }) => useOrgChart(null, 0, true, fullOrg),
      { initialProps: { fullOrg: false } },
    );

    const defaultSignal = request.mock.calls[0]?.[1]?.signal;
    rerender({ fullOrg: true });

    expect(defaultSignal?.aborted).toBe(true);
    expect(request).toHaveBeenNthCalledWith(2, "/api/org-chart", expect.objectContaining({ method: "GET" }));
    await act(async () => defaultLoad.resolve(jsonResult([root])));
    expect(result.current).toEqual({ status: "loading" });
    const completeRoot = { ...root, fullName: "Complete root" };
    await act(async () => fullLoad.resolve(jsonResult([completeRoot])));
    expect(result.current).toEqual({ status: "loaded", roots: [completeRoot] });
  });

  it("requests only the encoded focused tree for a present ID", async () => {
    request.mockResolvedValue(jsonResult(root));

    const { result } = renderHook(() => useOrgChart({ kind: "user", id: "user/id ?" }));

    expect(request).toHaveBeenCalledWith(
      "/api/org-chart/focused-user/user%2Fid%20%3F",
      expect.objectContaining({ method: "GET" }),
    );
    expect(request).not.toHaveBeenCalledWith("/api/org-chart/default", expect.anything());
    await waitFor(() => expect(result.current).toEqual({ status: "loaded", roots: [root] }));
  });

  it("requests and accepts a team forest with an externally managed root", async () => {
    const teamRoot = { ...root, managerId: "external-manager" };
    request.mockResolvedValue(jsonResult([teamRoot]));

    const { result } = renderHook(() => useOrgChart({ kind: "team", id: "team/id ?" }));

    expect(request).toHaveBeenCalledWith(
      "/api/org-chart/focused-team/team%2Fid%20%3F",
      expect.objectContaining({ method: "GET" }),
    );
    await waitFor(() => expect(result.current).toEqual({ status: "loaded", roots: [teamRoot] }));
  });

  it("stays idle and starts no request while disabled", () => {
    const { result } = renderHook(() => useOrgChart(null, 0, false));

    expect(result.current).toEqual({ status: "idle" });
    expect(request).not.toHaveBeenCalled();
  });

  it("aborts and restarts requests when the committed focused ID changes", async () => {
    const fullLoad = deferred<ApiRequestResult>();
    const focusedLoad = deferred<ApiRequestResult>();
    const teamLoad = deferred<ApiRequestResult>();
    const resetLoad = deferred<ApiRequestResult>();
    request
      .mockReturnValueOnce(fullLoad.promise)
      .mockReturnValueOnce(focusedLoad.promise)
      .mockReturnValueOnce(teamLoad.promise)
      .mockReturnValueOnce(resetLoad.promise);

    const initialProps: { focus: { kind: "user" | "team"; id: string } | null } = { focus: null };
    const { rerender, result } = renderHook(
      ({ focus }) => useOrgChart(focus),
      { initialProps },
    );
    const fullSignal = request.mock.calls[0]?.[1]?.signal;

    rerender({ focus: { kind: "user", id: "root-1" } });
    const focusedSignal = request.mock.calls[1]?.[1]?.signal;
    rerender({ focus: { kind: "team", id: "team-1" } });
    const teamSignal = request.mock.calls[2]?.[1]?.signal;
    rerender({ focus: null });

    expect(fullSignal?.aborted).toBe(true);
    expect(focusedSignal?.aborted).toBe(true);
    expect(teamSignal?.aborted).toBe(true);
    expect(request).toHaveBeenNthCalledWith(1, "/api/org-chart/default", expect.objectContaining({ method: "GET" }));
    expect(request).toHaveBeenNthCalledWith(2, "/api/org-chart/focused-user/root-1", expect.objectContaining({ method: "GET" }));
    expect(request).toHaveBeenNthCalledWith(3, "/api/org-chart/focused-team/team-1", expect.objectContaining({ method: "GET" }));
    expect(request).toHaveBeenNthCalledWith(4, "/api/org-chart/default", expect.objectContaining({ method: "GET" }));

    resetLoad.resolve(jsonResult([root]));
    await waitFor(() => expect(result.current).toEqual({ status: "loaded", roots: [root] }));
  });

  it("ignores a stale focused completion after Reset", async () => {
    const focusedLoad = deferred<ApiRequestResult>();
    const resetLoad = deferred<ApiRequestResult>();
    request.mockReturnValueOnce(focusedLoad.promise).mockReturnValueOnce(resetLoad.promise);

    const initialProps: { focus: { kind: "user"; id: string } | null } = {
      focus: { kind: "user", id: "root-1" },
    };
    const { rerender, result } = renderHook(
      ({ focus }) => useOrgChart(focus),
      { initialProps },
    );

    rerender({ focus: null });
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
    const initialProps: { focus: { kind: "user"; id: string } | null } = { focus: null };
    const { result, rerender } = renderHook(
      ({ focus }) => useOrgChart(focus),
      { initialProps },
    );
    await waitFor(() => expect(result.current.status).toBe("loaded"));
    rerender({ focus: { kind: "user", id: "root-1" } });
    expect(result.current).toEqual({ status: "loading" });
    rerender({ focus: null });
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
      ({ submission }) => useOrgChart({ kind: "user", id: "root-1" }, submission),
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
      ({ submission }) => useOrgChart({ kind: "user", id: "root-1" }, submission),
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

    const { result } = renderHook(() => useOrgChart({ kind: "user", id: "root-1" }));

    await waitFor(() => expect(result.current).toEqual({ status: "error" }));
  });

  it.each([
    ["404 response", jsonResult({}, 404)],
    ["malformed forest", jsonResult(root)],
  ])("moves to the safe error state after a team %s", async (_label, response) => {
    request.mockResolvedValue(response);

    const { result } = renderHook(() => useOrgChart({ kind: "team", id: "team-1" }));

    await waitFor(() => expect(result.current).toEqual({ status: "error" }));
  });
});
