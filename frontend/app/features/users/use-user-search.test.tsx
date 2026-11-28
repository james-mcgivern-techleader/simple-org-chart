import { act, renderHook, waitFor } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";

import type { ApiRequest, ApiRequestResult } from "../../auth/session";
import type { UserSearchOption } from "./model";
import { useUserSearch } from "./use-user-search";

const candidates: UserSearchOption[] = [
  {
    id: "018f09e0-7c21-7a12-9c4e-1f41d80e147b",
    fullName: "Li Wei",
    email: "wei@example.com",
    positionId: null,
  },
  {
    id: "018f09e0-7c21-7a12-9c4e-1f41d80e147c",
    fullName: "Li Wen",
    email: "wen@example.com",
    positionId: null,
  },
  {
    id: "018f09e0-7c21-7a12-9c4e-1f41d80e147d",
    fullName: "Liam Smith",
    email: "liam@example.com",
    positionId: null,
  },
];

function jsonResult(payload: unknown, status = 200): ApiRequestResult {
  return {
    kind: "success",
    response: new Response(JSON.stringify(payload), {
      status,
      headers: { "Content-Type": "application/json" },
    }),
  };
}

function deferred<T>(): { promise: Promise<T>; resolve: (value: T) => void } {
  let resolve!: (value: T) => void;
  const promise = new Promise<T>((resolver) => {
    resolve = resolver;
  });
  return { promise, resolve };
}

function requestedUrl(input: RequestInfo | URL): URL {
  return new URL(input instanceof Request ? input.url : input.toString(), window.location.href);
}

function renderUserSearch(
  request: ApiRequest,
  value: UserSearchOption | null = null,
  onChange = vi.fn<(value: UserSearchOption | null) => void>(),
) {
  const rendered = renderHook(
    ({ selected }) => useUserSearch({ request, value: selected, onChange }),
    { initialProps: { selected: value } },
  );
  return { ...rendered, onChange };
}

describe("useUserSearch querying", () => {
  it("requests the first three raw characters and narrows longer input locally", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(jsonResult(candidates));
    const { result } = renderUserSearch(request);

    act(() => result.current.input("Li"));
    expect(result.current.validationText).toBe("Type at least 3 characters.");
    expect(request).not.toHaveBeenCalled();

    act(() => result.current.input("Li "));
    expect(result.current.searchState).toBe("loading");
    await waitFor(() => expect(result.current.searchState).toBe("loaded"));
    expect(requestedUrl(request.mock.calls[0][0]).searchParams.get("query")).toBe("Li ");

    act(() => result.current.input("Li W"));
    expect(result.current.visibleOptions.map(({ id }) => id)).toEqual([
      candidates[0].id,
      candidates[1].id,
    ]);
    expect(request).toHaveBeenCalledOnce();
  });

  it("reuses a normalized seed cache while retaining raw trailing whitespace", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(jsonResult(candidates));
    const { result } = renderUserSearch(request);

    act(() => result.current.input("LI Wei"));
    await waitFor(() => expect(result.current.searchState).toBe("loaded"));
    expect(requestedUrl(request.mock.calls[0][0]).searchParams.get("query")).toBe("LI ");

    act(() => result.current.input("li Wen"));
    expect(result.current.visibleOptions.map(({ id }) => id)).toEqual([candidates[1].id]);
    expect(request).toHaveBeenCalledOnce();
  });

  it("reports leading-space and overlength validation without requesting", () => {
    const request = vi.fn<ApiRequest>();
    const { result } = renderUserSearch(request);

    act(() => result.current.input(" li"));
    expect(result.current.validationText).toBe("Search cannot start with whitespace.");
    act(() => result.current.input("x".repeat(201)));
    expect(result.current.validationText).toBe("Enter no more than 200 characters.");
    expect(request).not.toHaveBeenCalled();
  });

  it("represents an empty successful response as loaded with no visible options", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(jsonResult([]));
    const { result } = renderUserSearch(request);

    act(() => result.current.input("Nobody"));
    await waitFor(() => expect(result.current.searchState).toBe("loaded"));
    expect(result.current.visibleOptions).toEqual([]);
  });

  it("retries the current raw seed after failure", async () => {
    const request = vi
      .fn<ApiRequest>()
      .mockResolvedValueOnce(jsonResult({}, 500))
      .mockResolvedValueOnce(jsonResult(candidates));
    const { result } = renderUserSearch(request);

    act(() => result.current.input("Errant"));
    await waitFor(() => expect(result.current.searchState).toBe("error"));
    act(() => result.current.retry());
    expect(result.current.searchState).toBe("loading");
    await waitFor(() => expect(result.current.searchState).toBe("loaded"));
    expect(request).toHaveBeenCalledTimes(2);
    expect(requestedUrl(request.mock.calls[1][0]).searchParams.get("query")).toBe("Err");
  });

  it("suppresses stale responses and aborts pending work on unmount", async () => {
    const older = deferred<ApiRequestResult>();
    const newer = deferred<ApiRequestResult>();
    const request = vi.fn<ApiRequest>((input) =>
      requestedUrl(input).searchParams.get("query") === "Ali" ? older.promise : newer.promise,
    );
    const rendered = renderUserSearch(request);

    act(() => rendered.result.current.input("Alice"));
    const olderSignal = request.mock.calls[0]?.[1]?.signal;
    act(() => rendered.result.current.input("Betty"));
    expect(olderSignal?.aborted).toBe(true);

    await act(async () =>
      newer.resolve(
        jsonResult([
          {
            id: "028f09e0-7c21-7a12-9c4e-1f41d80e147b",
            fullName: "Betty Boss",
            email: "betty@example.com",
            positionId: null,
          },
        ]),
      ),
    );
    expect(rendered.result.current.visibleOptions.map(({ id }) => id)).toEqual([
      "028f09e0-7c21-7a12-9c4e-1f41d80e147b",
    ]);
    await act(async () =>
      older.resolve(
        jsonResult([
          {
            id: "038f09e0-7c21-7a12-9c4e-1f41d80e147b",
            fullName: "Alice Boss",
            email: "alice@example.com",
            positionId: null,
          },
        ]),
      ),
    );
    expect(rendered.result.current.visibleOptions.map(({ id }) => id)).toEqual([
      "028f09e0-7c21-7a12-9c4e-1f41d80e147b",
    ]);

    const pending = deferred<ApiRequestResult>();
    const unmountRequest = vi.fn<ApiRequest>().mockReturnValue(pending.promise);
    const unmounted = renderUserSearch(unmountRequest);
    act(() => unmounted.result.current.input("Carol"));
    const signal = unmountRequest.mock.calls[0]?.[1]?.signal;
    expect(signal?.aborted).toBe(false);
    unmounted.unmount();
    expect(signal?.aborted).toBe(true);
    await act(async () => pending.resolve(jsonResult(candidates)));
  });
});

describe("useUserSearch controlled selection", () => {
  // The org-chart search remounts this controller when its search domain changes.
  it("starts from transferable input and reports subsequent visible input changes", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(jsonResult(candidates));
    const onInputValueChange = vi.fn<(value: string) => void>();
    const { result } = renderHook(() =>
      useUserSearch({
        request,
        value: null,
        onChange: vi.fn(),
        initialInputValue: "Li ",
        onInputValueChange,
      }),
    );

    expect(result.current.inputValue).toBe("Li ");
    await waitFor(() => expect(result.current.searchState).toBe("loaded"));
    act(() => result.current.input("Li W"));
    expect(onInputValueChange).toHaveBeenCalledWith("Li W");
  });

  it("emits selection and clear changes without owning the selected value", () => {
    const request = vi.fn<ApiRequest>();
    const rendered = renderUserSearch(request);

    act(() => rendered.result.current.change(candidates[0]));
    expect(rendered.onChange).toHaveBeenCalledWith(candidates[0]);
    expect(rendered.result.current.selectedOption).toBeNull();
    rendered.rerender({ selected: candidates[0] });
    expect(rendered.result.current.selectedOption).toEqual(candidates[0]);

    rendered.rerender({ selected: null });
    expect(rendered.result.current.inputValue).toBe("");

    rendered.rerender({ selected: candidates[0] });

    act(() => rendered.result.current.change(null));
    expect(rendered.onChange).toHaveBeenLastCalledWith(null);
    rendered.rerender({ selected: null });
    expect(rendered.result.current.inputValue).toBe("");
  });

  it("clears a selected value when its displayed text is edited", () => {
    const onChange = vi.fn<(value: UserSearchOption | null) => void>();
    const rendered = renderUserSearch(vi.fn<ApiRequest>(), candidates[0], onChange);

    expect(rendered.result.current.inputValue).toBe("Li Wei");
    act(() => rendered.result.current.input("Li We"));
    expect(onChange).toHaveBeenCalledWith(null);
    rendered.rerender({ selected: null });
    expect(rendered.result.current.inputValue).toBe("Li We");
  });
});
