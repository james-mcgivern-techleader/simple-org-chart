import { act, renderHook } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";

import type { ApiRequestResult } from "../../auth/session";
import { useDirectoryPerson } from "./use-directory-person";

const session = vi.hoisted(() => ({ request: vi.fn() }));

vi.mock("../../auth/session-context", () => ({
  useSession: () => ({ request: session.request }),
}));

const personId = "018f09e0-7c21-7a12-9c4e-1f41d80e147b";
const detail = {
  summary: {
    friendlyName: "Ada",
    fullName: "Ada Lovelace",
    jobRole: "Principal Engineer",
    personId,
    positionId: "118f09e0-7c21-7a12-9c4e-1f41d80e147b",
    snippet: null,
    team: "Platform",
  },
  fields: [],
  managerChain: { items: [], total: 0 },
  directReports: { items: [], total: 0 },
  peers: { items: [], total: 0 },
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

describe("useDirectoryPerson", () => {
  beforeEach(() => session.request.mockReset());

  it("loads a route-selected person and retries a safe failure", async () => {
    session.request
      .mockResolvedValueOnce(jsonResult({}, 503))
      .mockResolvedValueOnce(jsonResult(detail));
    const { result } = renderHook(() => useDirectoryPerson(personId));

    expect(result.current.state).toEqual({ status: "loading" });
    await act(async () => Promise.resolve());
    expect(result.current.state).toEqual({ status: "error" });
    act(() => result.current.retry());
    expect(result.current.state).toEqual({ status: "loading" });
    await act(async () => Promise.resolve());
    expect(result.current.state).toEqual({ status: "loaded", detail });
  });

  it("renders an unavailable state for an excluded, absent, or positionless person", async () => {
    session.request.mockResolvedValue(jsonResult({}, 404));
    const { result } = renderHook(() => useDirectoryPerson(personId));

    await act(async () => Promise.resolve());
    expect(result.current.state).toEqual({ status: "unavailable" });
  });

  it("aborts a superseded route request and ignores its late response", async () => {
    let resolveFirst!: (value: ApiRequestResult) => void;
    const first = new Promise<ApiRequestResult>((resolve) => {
      resolveFirst = resolve;
    });
    session.request.mockReturnValueOnce(first).mockResolvedValueOnce(jsonResult(detail));
    const rendered = renderHook(({ id }) => useDirectoryPerson(id), {
      initialProps: { id: "218f09e0-7c21-7a12-9c4e-1f41d80e147b" },
    });
    await act(async () => Promise.resolve());
    const firstSignal = session.request.mock.calls[0][1]?.signal;

    rendered.rerender({ id: personId });
    await act(async () => Promise.resolve());
    expect(firstSignal?.aborted).toBe(true);
    expect(rendered.result.current.state).toEqual({ status: "loaded", detail });

    await act(async () => resolveFirst(jsonResult({ broken: true })));
    expect(rendered.result.current.state).toEqual({ status: "loaded", detail });
  });
});
