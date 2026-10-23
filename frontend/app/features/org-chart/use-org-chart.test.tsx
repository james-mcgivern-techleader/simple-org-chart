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

    const { result } = renderHook(() => useOrgChart());

    expect(result.current).toEqual({ status: "loading" });
    load.resolve(jsonResult([root]));
    await waitFor(() => expect(result.current).toEqual({ status: "loaded", roots: [root] }));
  });

  it.each([
    ["request failure", { kind: "access-denied" } as ApiRequestResult],
    ["malformed response", jsonResult([{ ...root, managerId: "external-manager" }])],
  ])("moves to the safe error state after a %s", async (_label, response) => {
    request.mockResolvedValue(response);

    const { result } = renderHook(() => useOrgChart());

    await waitFor(() => expect(result.current).toEqual({ status: "error" }));
  });

  it("aborts the request and ignores its completion after unmount", async () => {
    const load = deferred<ApiRequestResult>();
    request.mockReturnValue(load.promise);
    const view = renderHook(() => useOrgChart());
    const signal = request.mock.calls[0]?.[1]?.signal;

    expect(signal).toBeInstanceOf(AbortSignal);
    expect(signal?.aborted).toBe(false);
    view.unmount();
    expect(signal?.aborted).toBe(true);

    await act(async () => load.resolve(jsonResult([root])));
    expect(signal?.aborted).toBe(true);
  });
});
