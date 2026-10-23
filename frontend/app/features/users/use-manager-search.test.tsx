import { act, renderHook, waitFor } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";

import type { ApiRequest, ApiRequestResult } from "../../auth/session";
import { useManagerSearch } from "./use-manager-search";

const manager = {
  id: "manager-1",
  fullName: "Li Wei",
  email: "li@example.com",
  managerId: null,
  teamId: null,
  jobRoleId: "director",
  roles: ["USER"],
};

const candidates = [
  { id: manager.id, fullName: manager.fullName, email: manager.email, jobRoleId: manager.jobRoleId },
  { id: "manager-2", fullName: "Li Wen", email: "wen@example.com", jobRoleId: null },
  { id: "manager-3", fullName: "Liam Smith", email: "liam@example.com", jobRoleId: "lead" },
  { id: "edited-user", fullName: "Li Writer", email: "self@example.com", jobRoleId: "writer" },
];

const searchCandidates = candidates.map((candidate) => ({
  ...candidate,
  jobRoleName: candidate.jobRoleId === null ? null : `${candidate.jobRoleId} name`,
}));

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

function requestedUrl(input: RequestInfo | URL): URL {
  return new URL(input instanceof Request ? input.url : input.toString(), window.location.href);
}

function renderManagerSearch(
  request: ApiRequest,
  initialManagerId: string | null = null,
) {
  const onManagerIdChange = vi.fn();
  const rendered = renderHook(() => useManagerSearch({
    editedUserId: "edited-user",
    initialManagerId,
    onManagerIdChange,
    request,
  }));
  return { ...rendered, onManagerIdChange };
}

describe("useManagerSearch manager resolution", () => {
  it("resolves an initial manager without changing the controlled value", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(jsonResult(manager));
    const { result, onManagerIdChange } = renderManagerSearch(request, manager.id);

    expect(result.current.resolutionState).toBe("loading");
    await waitFor(() => expect(result.current.selectedOption).toEqual({
      id: manager.id,
      fullName: manager.fullName,
      email: manager.email,
      jobRoleId: manager.jobRoleId,
    }));
    expect(result.current.inputValue).toBe(manager.fullName);
    expect(result.current.resolutionState).toBe("resolved");
    expect(onManagerIdChange).not.toHaveBeenCalled();
  });

  it("does not request or resolve when the initial manager is null", () => {
    const request = vi.fn<ApiRequest>();
    const { result } = renderManagerSearch(request);

    expect(request).not.toHaveBeenCalled();
    expect(result.current.resolutionState).toBe("idle");
  });

  it("preserves an unresolved manager until explicitly cleared", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(jsonResult({}, 500));
    const { result, onManagerIdChange } = renderManagerSearch(request, manager.id);

    await waitFor(() => expect(result.current.resolutionState).toBe("error"));
    expect(onManagerIdChange).not.toHaveBeenCalled();
    act(() => result.current.clear());
    expect(result.current.resolutionState).toBe("idle");
    expect(onManagerIdChange).toHaveBeenCalledOnce();
    expect(onManagerIdChange).toHaveBeenCalledWith(null);
  });
});

describe("useManagerSearch searching", () => {
  it("uses the first three raw characters, filters locally, and excludes the edited user", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(jsonResult(searchCandidates));
    const { result } = renderManagerSearch(request);

    act(() => result.current.input("Li"));
    expect(result.current.validationText).toBe("Type at least 3 characters.");
    expect(request).not.toHaveBeenCalled();

    act(() => result.current.input("Li "));
    expect(result.current.searchState).toBe("loading");
    await waitFor(() => expect(result.current.searchState).toBe("loaded"));
    expect(requestedUrl(request.mock.calls[0][0]).searchParams.get("query")).toBe("Li ");

    act(() => result.current.input("Li W"));
    expect(result.current.visibleOptions.map(({ id }) => id)).toEqual(["manager-1", "manager-2"]);
    expect(request).toHaveBeenCalledOnce();
  });

  it("reuses case-insensitive seed cache while preserving each local query", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(jsonResult(searchCandidates));
    const { result } = renderManagerSearch(request);

    act(() => result.current.input("LI Wei"));
    await waitFor(() => expect(result.current.searchState).toBe("loaded"));
    expect(requestedUrl(request.mock.calls[0][0]).searchParams.get("query")).toBe("LI ");

    act(() => result.current.input("li Wen"));
    expect(result.current.searchState).toBe("loaded");
    expect(result.current.visibleOptions.map(({ id }) => id)).toEqual(["manager-2"]);
    expect(request).toHaveBeenCalledOnce();
  });

  it("retries the current raw seed after a failed search", async () => {
    const request = vi.fn<ApiRequest>()
      .mockResolvedValueOnce(jsonResult({}, 500))
      .mockResolvedValueOnce(jsonResult(searchCandidates));
    const { result } = renderManagerSearch(request);

    act(() => result.current.input("Errant"));
    await waitFor(() => expect(result.current.searchState).toBe("error"));
    act(() => result.current.retry());
    expect(result.current.searchState).toBe("loading");
    await waitFor(() => expect(result.current.searchState).toBe("loaded"));
    expect(request).toHaveBeenCalledTimes(2);
    expect(requestedUrl(request.mock.calls[1][0]).searchParams.get("query")).toBe("Err");
  });

  it("reports leading-whitespace and maximum-length validation without searching", () => {
    const request = vi.fn<ApiRequest>();
    const { result } = renderManagerSearch(request);

    act(() => result.current.input(" li"));
    expect(result.current.validationText).toBe("Search cannot start with whitespace.");
    act(() => result.current.input("x".repeat(201)));
    expect(result.current.validationText).toBe("Enter no more than 200 characters.");
    expect(request).not.toHaveBeenCalled();
  });

  it("selects and explicitly clears a manager through controlled callbacks", () => {
    const request = vi.fn<ApiRequest>();
    const { result, onManagerIdChange } = renderManagerSearch(request);

    act(() => result.current.change(candidates[0]));
    expect(result.current.selectedOption).toEqual(candidates[0]);
    expect(result.current.inputValue).toBe(candidates[0].fullName);
    expect(onManagerIdChange).toHaveBeenLastCalledWith(candidates[0].id);

    act(() => result.current.clear());
    expect(result.current.selectedOption).toBeNull();
    expect(result.current.inputValue).toBe("");
    expect(onManagerIdChange).toHaveBeenLastCalledWith(null);
  });

  it("rejects an older completion after a newer search generation", async () => {
    const older = deferred<ApiRequestResult>();
    const newer = deferred<ApiRequestResult>();
    const request = vi.fn<ApiRequest>((input) => {
      const query = requestedUrl(input).searchParams.get("query");
      return query === "Ali" ? older.promise : newer.promise;
    });
    const { result } = renderManagerSearch(request);

    act(() => result.current.input("Alice"));
    act(() => result.current.input("Betty"));
    await act(async () => newer.resolve(jsonResult([
      { id: "beta", fullName: "Betty Boss", email: "beta@example.com", jobRoleId: null, jobRoleName: null },
    ])));
    expect(result.current.visibleOptions.map(({ id }) => id)).toEqual(["beta"]);

    await act(async () => older.resolve(jsonResult([
      { id: "alice", fullName: "Alice Boss", email: "alice@example.com", jobRoleId: null, jobRoleName: null },
    ])));
    expect(result.current.visibleOptions.map(({ id }) => id)).toEqual(["beta"]);
  });

  it("does not let a late search repopulate an explicitly cleared manager", async () => {
    const pending = deferred<ApiRequestResult>();
    const request = vi.fn<ApiRequest>().mockReturnValue(pending.promise);
    const { result, onManagerIdChange } = renderManagerSearch(request);

    act(() => result.current.input("Betty"));
    act(() => result.current.clear());
    expect(result.current.inputValue).toBe("");
    expect(result.current.searchState).toBe("idle");
    expect(onManagerIdChange).toHaveBeenCalledWith(null);

    await act(async () => pending.resolve(jsonResult([
      { id: "beta", fullName: "Betty Boss", email: "beta@example.com", jobRoleId: null, jobRoleName: null },
    ])));
    expect(result.current.visibleOptions).toEqual([]);
    expect(result.current.searchState).toBe("idle");
  });

  it("aborts resolution and search work on unmount", () => {
    const resolutionRequest = vi.fn<ApiRequest>()
      .mockReturnValue(deferred<ApiRequestResult>().promise);
    const resolution = renderManagerSearch(resolutionRequest, manager.id);
    const resolutionSignal = resolutionRequest.mock.calls[0]?.[1]?.signal;
    expect(resolutionSignal).toBeInstanceOf(AbortSignal);
    expect(resolutionSignal?.aborted).toBe(false);
    resolution.unmount();
    expect(resolutionSignal?.aborted).toBe(true);

    const searchRequest = vi.fn<ApiRequest>()
      .mockReturnValue(deferred<ApiRequestResult>().promise);
    const search = renderManagerSearch(searchRequest);
    act(() => search.result.current.input("Betty"));
    const searchSignal = searchRequest.mock.calls[0]?.[1]?.signal;
    expect(searchSignal).toBeInstanceOf(AbortSignal);
    expect(searchSignal?.aborted).toBe(false);
    search.unmount();
    expect(searchSignal?.aborted).toBe(true);
  });
});
