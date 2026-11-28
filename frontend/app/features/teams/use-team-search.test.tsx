import { act, renderHook, waitFor } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";

import type { ApiRequest, ApiRequestResult } from "../../auth/session";
import type { TeamSearchOption } from "./model";
import { useTeamSearch } from "./use-team-search";

const candidates: TeamSearchOption[] = [
  { id: "0199aabb-5678-7abc-8def-0123456789a1", name: "Core Platform", colour: "#111111" },
  { id: "0199aabb-5678-7abc-8def-0123456789a2", name: "Developer Platform", colour: "#222222" },
  { id: "0199aabb-5678-7abc-8def-0123456789a3", name: "People", colour: "#333333" },
];

function jsonResult(payload: unknown, status = 200): ApiRequestResult {
  return { kind: "success", response: new Response(JSON.stringify(payload), { status }) };
}

function deferred<T>(): { promise: Promise<T>; resolve: (value: T) => void } {
  let resolve!: (value: T) => void;
  const promise = new Promise<T>((resolver) => {
    resolve = resolver;
  });
  return { promise, resolve };
}

function requestedQuery(request: ReturnType<typeof vi.fn<ApiRequest>>, index = 0): string | null {
  const input = request.mock.calls[index][0];
  return new URL(
    input instanceof Request ? input.url : input.toString(),
    window.location.href,
  ).searchParams.get("query");
}

function renderTeamSearch(
  request: ApiRequest,
  value: TeamSearchOption | null = null,
  onChange = vi.fn<(value: TeamSearchOption | null) => void>(),
  initialInputValue = "",
  onInputValueChange = vi.fn<(value: string) => void>(),
) {
  const rendered = renderHook(
    ({ selected }) =>
      useTeamSearch({
        request,
        value: selected,
        onChange,
        initialInputValue,
        onInputValueChange,
      }),
    { initialProps: { selected: value } },
  );
  return { ...rendered, onChange, onInputValueChange };
}

describe("useTeamSearch querying", () => {
  it("suppresses short input, requests the raw seed, and narrows locally", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(jsonResult(candidates));
    const { result } = renderTeamSearch(request);
    act(() => result.current.input("Pl"));
    expect(request).not.toHaveBeenCalled();
    act(() => result.current.input("Pla"));
    await waitFor(() => expect(result.current.searchState).toBe("loaded"));
    expect(requestedQuery(request)).toBe("Pla");
    act(() => result.current.input("Platform"));
    expect(result.current.visibleOptions.map(({ id }) => id)).toEqual([
      "0199aabb-5678-7abc-8def-0123456789a1",
      "0199aabb-5678-7abc-8def-0123456789a2",
    ]);
    expect(request).toHaveBeenCalledOnce();
  });

  it("preserves trailing whitespace and reuses a mixed-case seed", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(jsonResult(candidates));
    const { result } = renderTeamSearch(request);
    act(() => result.current.input("CORE "));
    await waitFor(() => expect(result.current.searchState).toBe("loaded"));
    expect(requestedQuery(request)).toBe("COR");
    act(() => result.current.input("core "));
    expect(result.current.visibleOptions.map(({ id }) => id)).toEqual([
      "0199aabb-5678-7abc-8def-0123456789a1",
    ]);
    expect(request).toHaveBeenCalledOnce();
  });

  it("supports initial input, validation, empty results, and retry", async () => {
    const request = vi
      .fn<ApiRequest>()
      .mockResolvedValueOnce(jsonResult({}, 500))
      .mockResolvedValueOnce(jsonResult([]));
    const { result } = renderTeamSearch(request, null, undefined, "Errant");
    await waitFor(() => expect(result.current.searchState).toBe("error"));
    act(() => result.current.retry());
    await waitFor(() => expect(result.current.searchState).toBe("loaded"));
    expect(result.current.visibleOptions).toEqual([]);
    act(() => result.current.input(" bad"));
    expect(result.current.validationText).toBe("Search cannot start with whitespace.");
  });

  it("suppresses stale responses and aborts work on unmount", async () => {
    const older = deferred<ApiRequestResult>();
    const newer = deferred<ApiRequestResult>();
    const request = vi
      .fn<ApiRequest>()
      .mockReturnValueOnce(older.promise)
      .mockReturnValueOnce(newer.promise);
    const rendered = renderTeamSearch(request);
    act(() => rendered.result.current.input("Alpha"));
    const oldSignal = request.mock.calls[0][1]?.signal;
    act(() => rendered.result.current.input("Betty"));
    expect(oldSignal?.aborted).toBe(true);
    await act(async () => newer.resolve(jsonResult([candidates[2]])));
    await act(async () => older.resolve(jsonResult([candidates[0]])));
    expect(rendered.result.current.visibleOptions.map(({ id }) => id)).toEqual([]);
    const currentSignal = request.mock.calls[1][1]?.signal;
    rendered.unmount();
    expect(currentSignal?.aborted).toBe(true);
  });
});

describe("useTeamSearch controlled selection", () => {
  it("emits selection, editing clears it, and reports visible input", () => {
    const rendered = renderTeamSearch(vi.fn<ApiRequest>(), candidates[0]);
    expect(rendered.result.current.inputValue).toBe("Core Platform");
    act(() => rendered.result.current.input("Core Plat"));
    expect(rendered.onChange).toHaveBeenCalledWith(null);
    expect(rendered.onInputValueChange).toHaveBeenCalledWith("Core Plat");
    rendered.rerender({ selected: null });
    act(() => rendered.result.current.change(candidates[1]));
    expect(rendered.onChange).toHaveBeenLastCalledWith(candidates[1]);
  });
});
