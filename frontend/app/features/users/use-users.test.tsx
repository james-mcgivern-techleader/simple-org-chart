import { act, renderHook, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import type { ApiRequest, ApiRequestResult } from "../../auth/session";
import type { User } from "./model";
import { useUsers } from "./use-users";

type SaveStatus =
  | "success"
  | "reporting-cycle"
  | "administrator-required"
  | "self-admin-change-not-allowed"
  | "failure";
type DeleteStatus = "deleted" | "in-use" | "administrator-required" | "self-delete" | "failure";

const { request } = vi.hoisted(() => ({ request: vi.fn<ApiRequest>() }));
vi.mock("../../auth/session-context", () => ({ useSession: () => ({ request }) }));
const ada = {
  id: "ada",
  fullName: "Ada",
  email: "ada@example.com",
  managerId: null,
  teamId: null,
  jobRoleId: null,
  supplierName: null,
  roles: ["USER"],
} as User;
const userInput = { ...ada, jobRoleId: "role-1" };
function json(payload: unknown, status = 200): ApiRequestResult {
  return { kind: "success", response: new Response(JSON.stringify(payload), { status }) };
}
function deferred<T>() {
  let resolve!: (value: T) => void;
  const promise = new Promise<T>((next) => {
    resolve = next;
  });
  return { promise, resolve };
}

describe("useUsers", () => {
  beforeEach(() => request.mockReset());

  it("loads instances independently and aborts a pending list on unmount", async () => {
    const pending = deferred<ApiRequestResult>();
    request.mockResolvedValueOnce(json([ada])).mockReturnValueOnce(pending.promise);
    const first = renderHook(() => useUsers());
    const second = renderHook(() => useUsers());
    expect(first.result.current.state).toEqual({ status: "loading" });
    await waitFor(() =>
      expect(first.result.current.state).toEqual({ status: "loaded", users: [ada] }),
    );
    expect(second.result.current.state).toEqual({ status: "loading" });
    const signal = request.mock.calls[1][1]?.signal;
    expect(signal?.aborted).toBe(false);
    second.unmount();
    expect(signal?.aborted).toBe(true);
    await act(async () => pending.resolve(json([])));
    expect(first.result.current.state).toEqual({ status: "loaded", users: [ada] });
  });

  it("fails the list atomically", async () => {
    request.mockResolvedValue(json([ada, { ...ada, email: 1 }]));
    const { result } = renderHook(() => useUsers());
    await waitFor(() => expect(result.current.state).toEqual({ status: "error" }));
  });

  it("reconciles create and update only after successful responses without mutating previous collections", async () => {
    const pending = deferred<ApiRequestResult>();
    const grace = { ...ada, id: "grace", fullName: "Grace" };
    request
      .mockResolvedValueOnce(json([ada]))
      .mockReturnValueOnce(pending.promise)
      .mockResolvedValueOnce(json({ ...ada, fullName: "Ada Byron" }));
    const { result } = renderHook(() => useUsers());
    await waitFor(() => expect(result.current.state.status).toBe("loaded"));
    const original = result.current.state;
    let creation!: Promise<SaveStatus>;
    act(() => {
      creation = result.current.create({ ...grace, jobRoleId: "role-1" });
    });
    expect(result.current.state).toBe(original);
    await act(async () => {
      pending.resolve(json(grace));
      expect(await creation).toBe("success");
    });
    await act(async () => {
      expect(await result.current.update("ada", { ...userInput, fullName: "Ada Byron" })).toBe("success");
    });
    expect(result.current.state).toEqual({
      status: "loaded",
      users: [{ ...ada, fullName: "Ada Byron" }, grace],
    });
    expect(original).toEqual({ status: "loaded", users: [ada] });
  });

  it("does not let an older update overwrite a newer update for the same user", async () => {
    const older = deferred<ApiRequestResult>();
    const newer = deferred<ApiRequestResult>();
    request.mockResolvedValueOnce(json([ada]))
      .mockReturnValueOnce(older.promise)
      .mockReturnValueOnce(newer.promise);
    const { result } = renderHook(() => useUsers());
    await waitFor(() => expect(result.current.state.status).toBe("loaded"));

    let olderUpdate!: Promise<SaveStatus>;
    let newerUpdate!: Promise<SaveStatus>;
    act(() => {
      olderUpdate = result.current.update("ada", { ...userInput, fullName: "Older name" });
      newerUpdate = result.current.update("ada", { ...userInput, fullName: "Newest name" });
    });
    await act(async () => {
      newer.resolve(json({ ...ada, fullName: "Newest name" }));
      expect(await newerUpdate).toBe("success");
    });
    await act(async () => {
      older.resolve(json({ ...ada, fullName: "Older name" }));
      expect(await olderUpdate).toBe("success");
    });

    expect(result.current.state).toEqual({
      status: "loaded",
      users: [{ ...ada, fullName: "Newest name" }],
    });
  });

  it("removes only the deleted user without mutating the previous collection", async () => {
    const grace = { ...ada, id: "grace", fullName: "Grace" };
    request
      .mockResolvedValueOnce(json([ada, grace]))
      .mockResolvedValueOnce({ kind: "success", response: new Response(null, { status: 204 }) });
    const { result } = renderHook(() => useUsers());
    await waitFor(() => expect(result.current.state.status).toBe("loaded"));
    const original = result.current.state;

    let deleted!: DeleteStatus;
    await act(async () => {
      deleted = await result.current.remove("grace");
    });

    expect(deleted).toBe("deleted");
    expect(result.current.state).toEqual({ status: "loaded", users: [ada] });
    expect(original).toEqual({ status: "loaded", users: [ada, grace] });
  });

  it.each([
    [json({ code: "USER_IN_USE" }, 409), "in-use"],
    [json({ code: "ADMINISTRATOR_REQUIRED" }, 409), "administrator-required"],
    [json({ code: "SELF_ADMIN_CHANGE_NOT_ALLOWED" }, 409), "self-delete"],
    [{ kind: "access-denied" } as ApiRequestResult, "failure"],
  ] as const)("preserves the loaded collection when deletion returns %s", async (response, expected) => {
    request.mockResolvedValueOnce(json([ada])).mockResolvedValueOnce(response);
    const { result } = renderHook(() => useUsers());
    await waitFor(() => expect(result.current.state.status).toBe("loaded"));
    const original = result.current.state;

    await act(async () => {
      await expect(result.current.remove("ada")).resolves.toBe(expected);
    });

    expect(result.current.state).toBe(original);
  });

  it("preserves the loaded collection when deletion rejects", async () => {
    request.mockResolvedValueOnce(json([ada])).mockRejectedValueOnce(new Error("network detail"));
    const { result } = renderHook(() => useUsers());
    await waitFor(() => expect(result.current.state.status).toBe("loaded"));
    const original = result.current.state;

    await act(async () => {
      await expect(result.current.remove("ada")).resolves.toBe("failure");
    });

    expect(result.current.state).toBe(original);
  });

  it("does not reconcile a completed deletion after unmount", async () => {
    const pending = deferred<ApiRequestResult>();
    request.mockResolvedValueOnce(json([ada])).mockReturnValueOnce(pending.promise);
    const hook = renderHook(() => useUsers());
    await waitFor(() => expect(hook.result.current.state.status).toBe("loaded"));
    const original = hook.result.current.state;
    let deletion!: Promise<DeleteStatus>;
    act(() => {
      deletion = hook.result.current.remove("ada");
    });

    hook.unmount();
    await act(async () => {
      pending.resolve({ kind: "success", response: new Response(null, { status: 204 }) });
      await expect(deletion).resolves.toBe("deleted");
    });

    expect(hook.result.current.state).toBe(original);
  });

  it.each([
    ["create", { kind: "access-denied" }, "failure"],
    ["update", json({ code: "REPORTING_CYCLE" }, 409), "reporting-cycle"],
    ["update", json({ code: "ADMINISTRATOR_REQUIRED" }, 409), "administrator-required"],
    ["update", json({ code: "SELF_ADMIN_CHANGE_NOT_ALLOWED" }, 409), "self-admin-change-not-allowed"],
  ] as const)(
    "returns %s status and preserves the loaded collection when it fails",
    async (operation, response, expectedStatus) => {
      request.mockResolvedValueOnce(json([ada])).mockResolvedValueOnce(response);
      const { result } = renderHook(() => useUsers());
      await waitFor(() => expect(result.current.state.status).toBe("loaded"));
      const original = result.current.state;
      await act(async () => {
        const saved =
          operation === "create"
            ? await result.current.create(userInput)
            : await result.current.update("ada", userInput);
        expect(saved).toBe(expectedStatus);
      });
      expect(result.current.state).toBe(original);
    },
  );
});
