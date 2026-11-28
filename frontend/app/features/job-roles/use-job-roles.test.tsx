import { act, renderHook, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";

import type { ApiRequest, ApiRequestResult } from "../../auth/session";
import { useJobRoles } from "./use-job-roles";

const { request } = vi.hoisted(() => ({
  request: vi.fn<ApiRequest>(),
}));

vi.mock("../../auth/session-context", () => ({
  useSession: () => ({ request }),
}));

const director = { id: "0199aabb-1234-7abc-8def-0123456789a1", name: "Director" };
const engineer = { id: "0199aabb-1234-7abc-8def-0123456789a2", name: "Engineer" };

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

describe("useJobRoles", () => {
  beforeEach(() => {
    request.mockReset();
  });

  it("starts independently in loading and sorts a successful catalogue by name", async () => {
    const firstLoad = deferred<ApiRequestResult>();
    const secondLoad = deferred<ApiRequestResult>();
    request.mockReturnValueOnce(firstLoad.promise).mockReturnValueOnce(secondLoad.promise);

    const first = renderHook(() => useJobRoles());
    const second = renderHook(() => useJobRoles());

    expect(first.result.current.state).toEqual({ status: "loading" });
    expect(second.result.current.state).toEqual({ status: "loading" });

    firstLoad.resolve(jsonResult([engineer, director]));
    await waitFor(() =>
      expect(first.result.current.state).toEqual({
        status: "loaded",
        jobRoles: [director, engineer],
      }),
    );
    expect(second.result.current.state).toEqual({ status: "loading" });

    secondLoad.resolve(jsonResult([]));
    await waitFor(() =>
      expect(second.result.current.state).toEqual({
        status: "loaded",
        jobRoles: [],
      }),
    );
  });

  it.each([
    ["failed request", { kind: "access-denied" } as ApiRequestResult],
    [
      "partly malformed response",
      jsonResult([director, { id: "0199aabb-1234-7abc-8def-0123456789a3", title: "Architect" }]),
    ],
  ])("moves atomically to the safe error state after a %s", async (_label, response) => {
    request.mockResolvedValue(response);

    const { result } = renderHook(() => useJobRoles());

    await waitFor(() => expect(result.current.state).toEqual({ status: "error" }));
  });

  it("aborts the catalogue request when the hook unmounts", () => {
    request.mockReturnValue(deferred<ApiRequestResult>().promise);

    const { unmount } = renderHook(() => useJobRoles());
    const signal = request.mock.calls[0]?.[1]?.signal;

    expect(signal).toBeInstanceOf(AbortSignal);
    expect(signal?.aborted).toBe(false);
    unmount();
    expect(signal?.aborted).toBe(true);
  });

  it("adds a successfully created role and preserves name ordering", async () => {
    const architect = { id: "0199aabb-1234-7abc-8def-0123456789a3", name: "Architect" };
    request
      .mockResolvedValueOnce(jsonResult([engineer, director]))
      .mockResolvedValueOnce(jsonResult(architect, 201));
    const { result } = renderHook(() => useJobRoles());
    await waitFor(() => expect(result.current.state.status).toBe("loaded"));

    let saved = false;
    await act(async () => {
      saved = await result.current.create({ name: architect.name });
    });

    expect(saved).toBe(true);
    expect(result.current.state).toEqual({
      status: "loaded",
      jobRoles: [architect, director, engineer],
    });
  });

  it("reconciles a successful update by id and re-sorts the catalogue", async () => {
    const principal = { ...engineer, name: "Principal Engineer" };
    request
      .mockResolvedValueOnce(jsonResult([engineer, director]))
      .mockResolvedValueOnce(jsonResult(principal));
    const { result } = renderHook(() => useJobRoles());
    await waitFor(() => expect(result.current.state.status).toBe("loaded"));

    let saved = false;
    await act(async () => {
      saved = await result.current.update(engineer.id, { name: principal.name });
    });

    expect(saved).toBe(true);
    expect(result.current.state).toEqual({
      status: "loaded",
      jobRoles: [director, principal],
    });
  });

  it("does not let an older update overwrite a newer update for the same role", async () => {
    const olderUpdate = deferred<ApiRequestResult>();
    const newerUpdate = deferred<ApiRequestResult>();
    request
      .mockResolvedValueOnce(jsonResult([engineer]))
      .mockReturnValueOnce(olderUpdate.promise)
      .mockReturnValueOnce(newerUpdate.promise);
    const { result } = renderHook(() => useJobRoles());
    await waitFor(() => expect(result.current.state.status).toBe("loaded"));

    let olderPromise!: Promise<boolean>;
    let newerPromise!: Promise<boolean>;
    act(() => {
      olderPromise = result.current.update(engineer.id, { name: "Old name" });
      newerPromise = result.current.update(engineer.id, { name: "Newest name" });
    });
    newerUpdate.resolve(jsonResult({ ...engineer, name: "Newest name" }));
    await act(async () => {
      await newerPromise;
    });
    olderUpdate.resolve(jsonResult({ ...engineer, name: "Old name" }));
    await act(async () => {
      await olderPromise;
    });

    expect(result.current.state).toEqual({
      status: "loaded",
      jobRoles: [{ ...engineer, name: "Newest name" }],
    });
  });

  it("removes a role only after the server confirms deletion", async () => {
    request
      .mockResolvedValueOnce(jsonResult([engineer, director]))
      .mockResolvedValueOnce({ kind: "success", response: new Response(null, { status: 204 }) });
    const { result } = renderHook(() => useJobRoles());
    await waitFor(() => expect(result.current.state.status).toBe("loaded"));

    let outcome: "deleted" | "in-use" | "failure" = "failure";
    await act(async () => {
      outcome = await result.current.remove(director.id);
    });

    expect(outcome).toBe("deleted");
    expect(result.current.state).toEqual({ status: "loaded", jobRoles: [engineer] });
  });

  it.each([
    [
      "create",
      async (
        result: ReturnType<typeof renderHook<ReturnType<typeof useJobRoles>, unknown>>["result"],
      ) => result.current.create({ name: "Architect" }),
    ],
    [
      "update",
      async (
        result: ReturnType<typeof renderHook<ReturnType<typeof useJobRoles>, unknown>>["result"],
      ) => result.current.update(engineer.id, { name: "Principal Engineer" }),
    ],
  ])("returns false and preserves the catalogue when %s fails", async (_label, mutate) => {
    request
      .mockResolvedValueOnce(jsonResult([engineer, director]))
      .mockResolvedValueOnce({ kind: "access-denied" });
    const hook = renderHook(() => useJobRoles());
    await waitFor(() => expect(hook.result.current.state.status).toBe("loaded"));

    let saved = true;
    await act(async () => {
      saved = await mutate(hook.result);
    });

    expect(saved).toBe(false);
    expect(hook.result.current.state).toEqual({
      status: "loaded",
      jobRoles: [director, engineer],
    });
  });

  it.each([
    [
      "in-use" as const,
      jsonResult(
        { code: "JOB_ROLE_IN_USE", status: 409, message: "In use", path: "/api/job-roles" },
        409,
      ),
    ],
    ["failure" as const, jsonResult({ code: "SOMETHING_ELSE" }, 409)],
  ])("returns %s and preserves the role after rejected deletion", async (expected, response) => {
    request.mockResolvedValueOnce(jsonResult([engineer, director])).mockResolvedValueOnce(response);
    const { result } = renderHook(() => useJobRoles());
    await waitFor(() => expect(result.current.state.status).toBe("loaded"));

    let outcome: "deleted" | "in-use" | "failure" = "deleted";
    await act(async () => {
      outcome = await result.current.remove(director.id);
    });

    expect(outcome).toBe(expected);
    expect(result.current.state).toEqual({
      status: "loaded",
      jobRoles: [director, engineer],
    });
  });
});
