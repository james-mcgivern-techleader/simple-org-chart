import { act, renderHook, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import type { ApiRequest, ApiRequestResult } from "../../auth/session";
import type { User, UserPage, UserPageQuery } from "./model";
import { useUsers } from "./use-users";

type SaveStatus =
  | "success"
  | "position-occupied"
  | "administrator-required"
  | "self-admin-change-not-allowed"
  | "failure";
const { request } = vi.hoisted(() => ({ request: vi.fn<ApiRequest>() }));
vi.mock("../../auth/session-context", () => ({ useSession: () => ({ request }) }));

const ada = {
  id: "018f09e0-7c21-7a12-9c4e-1f41d80e147b",
  fullName: "Ada",
  email: "ada@example.com",
  positionId: "018f09e0-7c21-7a12-9c4e-1f41d80e147c",
  supplierName: null,
  roles: ["USER"],
} as User;
const query: UserPageQuery = {
  page: 0,
  size: 25,
  sortField: "fullName",
  sortDirection: "asc",
  searchField: "fullName",
  searchQuery: "",
  healthFilter: null,
};
const page = (users: User[], overrides: Partial<UserPage> = {}): UserPage => ({
  users,
  page: 0,
  size: 25,
  totalElements: users.length,
  totalPages: users.length === 0 ? 0 : 1,
  ...overrides,
});
const loaded = (
  value: UserPage,
  overrides: Partial<{ refreshing: boolean; error: boolean }> = {},
) => ({
  status: "loaded" as const,
  page: value,
  refreshing: false,
  error: false,
  ...overrides,
});
const json = (payload: unknown, status = 200): ApiRequestResult => ({
  kind: "success",
  response: new Response(JSON.stringify(payload), { status }),
});
function deferred<T>() {
  let resolve!: (value: T) => void;
  const promise = new Promise<T>((next) => {
    resolve = next;
  });
  return { promise, resolve };
}

describe("useUsers", () => {
  beforeEach(() => request.mockReset());

  it("loads a page for the query and aborts a superseded request", async () => {
    const pending = deferred<ApiRequestResult>();
    request.mockReturnValueOnce(pending.promise).mockResolvedValueOnce(json(page([], { page: 1 })));
    const hook = renderHook(({ value }) => useUsers(value), { initialProps: { value: query } });
    const firstSignal = request.mock.calls[0][1]?.signal;
    hook.rerender({ value: { ...query, page: 1 } });
    expect(firstSignal?.aborted).toBe(true);
    await waitFor(() => expect(hook.result.current.state).toEqual(loaded(page([], { page: 1 }))));
    expect(request.mock.calls[1][0]).toContain("page=1");
    await act(async () => pending.resolve(json(page([ada]))));
    expect(hook.result.current.state).toEqual(loaded(page([], { page: 1 })));
  });

  it("fails a malformed page atomically", async () => {
    request.mockResolvedValue(json({ ...page([ada]), totalElements: "26", totalPages: 1 }));
    const { result } = renderHook(() => useUsers(query));
    await waitFor(() => expect(result.current.state).toEqual({ status: "error" }));
  });

  it("keeps the current page visible while refreshing and preserves controls after failure", async () => {
    const pending = deferred<ApiRequestResult>();
    request.mockResolvedValueOnce(json(page([ada]))).mockReturnValueOnce(pending.promise);
    const hook = renderHook(({ value }) => useUsers(value), { initialProps: { value: query } });
    await waitFor(() => expect(hook.result.current.state).toEqual(loaded(page([ada]))));

    hook.rerender({ value: { ...query, searchQuery: "next" } });
    await waitFor(() =>
      expect(hook.result.current.state).toEqual(loaded(page([ada]), { refreshing: true })),
    );
    await act(async () => pending.resolve(json({ message: "private" }, 500)));
    await waitFor(() =>
      expect(hook.result.current.state).toEqual(loaded(page([ada]), { error: true })),
    );
  });

  it.each(["create", "update", "remove"] as const)(
    "reloads the active query after a successful %s",
    async (operation) => {
      const changed = { ...ada, fullName: "Ada Byron" };
      request.mockResolvedValueOnce(json(page([ada])));
      if (operation === "remove") {
        request.mockResolvedValueOnce({
          kind: "success",
          response: new Response(null, { status: 204 }),
        });
        request.mockResolvedValueOnce(json(page([])));
      } else {
        request.mockResolvedValueOnce(json(changed));
        request.mockResolvedValueOnce(json(page([changed])));
      }
      const { result } = renderHook(() => useUsers(query));
      await waitFor(() => expect(result.current.state).toEqual(loaded(page([ada]))));
      await act(async () => {
        if (operation === "create")
          await expect(
            result.current.create({ ...changed, positionId: ada.positionId! }),
          ).resolves.toBe("success");
        else if (operation === "update")
          await expect(
            result.current.update(ada.id, { ...changed, positionId: ada.positionId! }),
          ).resolves.toBe("success");
        else await expect(result.current.remove(ada.id)).resolves.toBe("deleted");
      });
      await waitFor(() =>
        expect(result.current.state).toEqual(
          loaded(operation === "remove" ? page([]) : page([changed])),
        ),
      );
      expect(request.mock.calls[2][0]).toContain("page=0");
    },
  );

  it("ignores an older update completion for the same user", async () => {
    const older = deferred<ApiRequestResult>();
    const newer = deferred<ApiRequestResult>();
    request
      .mockResolvedValueOnce(json(page([ada])))
      .mockReturnValueOnce(older.promise)
      .mockReturnValueOnce(newer.promise)
      .mockResolvedValueOnce(json(page([{ ...ada, fullName: "Newest" }])));
    const { result } = renderHook(() => useUsers(query));
    await waitFor(() => expect(result.current.state.status).toBe("loaded"));
    let olderUpdate!: Promise<SaveStatus>;
    let newerUpdate!: Promise<SaveStatus>;
    act(() => {
      olderUpdate = result.current.update(ada.id, {
        ...ada,
        positionId: ada.positionId!,
        fullName: "Older",
      });
      newerUpdate = result.current.update(ada.id, {
        ...ada,
        positionId: ada.positionId!,
        fullName: "Newest",
      });
    });
    await act(async () => {
      newer.resolve(json({ ...ada, fullName: "Newest" }));
      await expect(newerUpdate).resolves.toBe("success");
    });
    await waitFor(() => expect(request).toHaveBeenCalledTimes(4));
    await act(async () => {
      older.resolve(json({ ...ada, fullName: "Older" }));
      await expect(olderUpdate).resolves.toBe("success");
    });
    expect(request).toHaveBeenCalledTimes(4);
    await waitFor(() =>
      expect(result.current.state).toEqual(loaded(page([{ ...ada, fullName: "Newest" }]))),
    );
  });

  it("does not reload after a failed mutation or a success completed after unmount", async () => {
    const pending = deferred<ApiRequestResult>();
    request
      .mockResolvedValueOnce(json(page([ada])))
      .mockResolvedValueOnce(
        json(
          { code: "POSITION_OCCUPIED", message: "detail", path: "/api/users/id", status: 409 },
          409,
        ),
      )
      .mockReturnValueOnce(pending.promise);
    const hook = renderHook(() => useUsers(query));
    await waitFor(() => expect(hook.result.current.state.status).toBe("loaded"));
    const original = hook.result.current.state;
    await act(async () => {
      await expect(
        hook.result.current.update(ada.id, { ...ada, positionId: ada.positionId! }),
      ).resolves.toBe("position-occupied");
    });
    expect(hook.result.current.state).toBe(original);
    expect(request).toHaveBeenCalledTimes(2);
    let creation!: Promise<SaveStatus>;
    act(() => {
      creation = hook.result.current.create({ ...ada, positionId: ada.positionId! });
    });
    hook.unmount();
    await act(async () => {
      pending.resolve(json(ada));
      await expect(creation).resolves.toBe("success");
    });
    expect(request).toHaveBeenCalledTimes(3);
  });
});
