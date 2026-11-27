import { act, renderHook, waitFor } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import type { ReactNode } from "react";
import { SessionProvider } from "../../auth/session-context";
import { usePositions } from "./use-positions";
import { deferred, ids, json, mockFetch, positions } from "./test-support";
const wrapper = ({ children }: { children: ReactNode }) => (
  <SessionProvider>{children}</SessionProvider>
);
afterEach(() => vi.unstubAllGlobals());
describe("usePositions", () => {
  it.each([null, { ...positions[0], id: ids.user }])(
    "keeps existing state for invalid update response %j",
    async (payload) => {
      mockFetch((path, init) =>
        path.endsWith(ids.vacant) && init?.method === "PUT"
          ? json(payload)
          : undefined,
      );
      const hook = renderHook(() => usePositions(), { wrapper });
      await waitFor(() =>
        expect(hook.result.current.state.status).toBe("loaded"),
      );
      let result;
      await act(async () => {
        result = await hook.result.current.update(ids.vacant, positions[0]);
      });
      expect(result).toBe(false);
      expect(hook.result.current.state.status).toBe("loaded");
    },
  );
  it("retains rows until a validated mutation succeeds then revalidates the whole catalogue", async () => {
    const pending = deferred<Response>();
    let saved = false;
    const fetch = mockFetch((path, init) => {
      if (init?.method === "POST") return pending.promise;
      if (path === "/api/positions" && saved)
        return json([...positions, { ...positions[0], id: ids.user }]);
    });
    const hook = renderHook(() => usePositions(), { wrapper });
    await waitFor(() =>
      expect(hook.result.current.state.status).toBe("loaded"),
    );
    let operation!: Promise<boolean>;
    act(() => {
      operation = hook.result.current.create(positions[0]);
    });
    expect(
      hook.result.current.state.status === "loaded" &&
        hook.result.current.state.positions,
    ).toHaveLength(2);
    saved = true;
    await act(async () => {
      pending.resolve(json({ ...positions[0], id: ids.user }, 201));
      await operation;
    });
    await waitFor(() =>
      expect(
        hook.result.current.state.status === "loaded" &&
          hook.result.current.state.positions,
      ).toHaveLength(3),
    );
    expect(
      fetch.mock.calls.filter(([path]) => path === "/api/positions"),
    ).toHaveLength(3);
  });
  it("does not delete an occupied position or a position with reports locally", async () => {
    const fetch = mockFetch();
    const hook = renderHook(() => usePositions(), { wrapper });
    await waitFor(() =>
      expect(hook.result.current.state.status).toBe("loaded"),
    );
    await expect(hook.result.current.remove(ids.occupied)).resolves.toBe(
      "occupied",
    );
    await expect(hook.result.current.remove(ids.vacant)).resolves.toBe(
      "has-reports",
    );
    expect(fetch.mock.calls.some(([, init]) => init?.method === "DELETE")).toBe(
      false,
    );
  });
  it.each([
    [409, { code: "POSITION_OCCUPIED", message: "detail", path: "/api/positions/id", status: 409 }, "occupied"],
    [409, { code: "POSITION_IN_USE", message: "detail", path: "/api/positions/id", status: 409 }, "has-reports"],
    [200, {}, "failure"],
  ])(
    "retains a vacant leaf on deletion response %s %j",
    async (status, payload, expected) => {
      mockFetch((path, init) => {
        if (init?.method === "DELETE") return json(payload, status as number);
        if (path === "/api/positions") return json([positions[0]]);
      });
      const hook = renderHook(() => usePositions(), { wrapper });
      await waitFor(() =>
        expect(hook.result.current.state.status).toBe("loaded"),
      );
      let result;
      await act(async () => {
        result = await hook.result.current.remove(ids.vacant);
      });
      expect(result).toBe(expected);
      expect(
        hook.result.current.state.status === "loaded" &&
          hook.result.current.state.positions,
      ).toHaveLength(1);
    },
  );
});
