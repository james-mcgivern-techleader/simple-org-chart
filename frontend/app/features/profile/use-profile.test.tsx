import { act, renderHook, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";

import type { ApiRequest, ApiRequestResult } from "../../auth/session";
import type { Profile, ProfileInput } from "./model";
import { emptyProfileDocument } from "./test-profile-document";
import { useProfile } from "./use-profile";

const { refresh, request, session } = vi.hoisted(() => {
  const request = vi.fn<ApiRequest>();
  return {
    refresh: vi.fn<() => Promise<void>>(),
    request,
    session: { request: request as ApiRequest },
  };
});

vi.mock("../../auth/session-context", () => ({
  useSession: () => ({ refresh, request: session.request }),
}));

const profile: Profile = {
  id: "018f09e0-7c21-7a12-9c4e-1f41d80e147b",
  fullName: "Ada Lovelace",
  email: "ada@example.com",
  positionId: "018f09e0-7c21-7a12-9c4e-1f41d80e147c",
  managerPositionId: null,
  teamId: "018f09e0-7c21-7a12-9c4e-1f41d80e147d",
  jobRoleId: null,
  supplierName: "External Partners Ltd",
  roles: ["USER"],
  profile: emptyProfileDocument,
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

function deferred<T>(): { promise: Promise<T>; resolve: (value: T) => void } {
  let resolve!: (value: T) => void;
  const promise = new Promise<T>((nextResolve) => {
    resolve = nextResolve;
  });
  return { promise, resolve };
}

function input(overrides: Partial<ProfileInput> = {}): ProfileInput {
  return {
    fullName: profile.fullName,
    managerPositionId: profile.managerPositionId,
    teamId: profile.teamId,
    jobRoleId: "018f09e0-7c21-7a12-9c4e-1f41d80e147e",
    supplierName: profile.supplierName,
    ...overrides,
  };
}

describe("useProfile", () => {
  beforeEach(() => {
    session.request = request;
    request.mockReset();
    refresh.mockReset();
    refresh.mockResolvedValue();
  });

  it("loads the profile into an idle editable state", async () => {
    request.mockResolvedValue(jsonResult(profile));

    const { result } = renderHook(() => useProfile());

    expect(result.current.state).toEqual({ status: "loading" });
    await waitFor(() =>
      expect(result.current.state).toEqual({
        status: "loaded",
        profile,
        saveStatus: "idle",
      }),
    );
  });

  it("moves to a safe load error when the profile response is malformed", async () => {
    request.mockResolvedValue(jsonResult({ ...profile, roles: ["OWNER"] }));

    const { result } = renderHook(() => useProfile());

    await waitFor(() => expect(result.current.state).toEqual({ status: "error" }));
  });

  it("aborts the profile load when the hook unmounts", () => {
    request.mockReturnValue(deferred<ApiRequestResult>().promise);

    const { unmount } = renderHook(() => useProfile());
    const signal = request.mock.calls[0]?.[1]?.signal;

    expect(signal).toBeInstanceOf(AbortSignal);
    expect(signal?.aborted).toBe(false);
    unmount();
    expect(signal?.aborted).toBe(true);
  });

  it("refreshes the session before reporting a successful save", async () => {
    const refreshCompletion = deferred<void>();
    const savedProfile = { ...profile, fullName: "Ada Byron" };
    request
      .mockResolvedValueOnce(jsonResult(profile))
      .mockResolvedValueOnce(jsonResult(savedProfile));
    refresh.mockReturnValue(refreshCompletion.promise);
    const { result } = renderHook(() => useProfile());
    await waitFor(() => expect(result.current.state.status).toBe("loaded"));

    let saveResult!: Promise<boolean>;
    act(() => {
      saveResult = result.current.save(input({ fullName: savedProfile.fullName }));
    });

    await waitFor(() => expect(refresh).toHaveBeenCalledOnce());
    expect(result.current.state).toEqual({
      status: "loaded",
      profile: savedProfile,
      saveStatus: "saving",
    });

    await act(async () => {
      refreshCompletion.resolve();
      expect(await saveResult).toBe(true);
    });
    expect(result.current.state).toEqual({
      status: "loaded",
      profile: savedProfile,
      saveStatus: "saved",
    });
  });

  it("keeps a save response ahead of a stale load but accepts a later profile reload", async () => {
    const savedProfile = { ...profile, fullName: "Ada Byron" };
    const staleLoad = deferred<ApiRequestResult>();
    const refreshCompletion = deferred<void>();
    request.mockResolvedValueOnce(jsonResult(profile));
    refresh.mockReturnValue(refreshCompletion.promise);
    const rendered = renderHook(() => useProfile());
    await waitFor(() => expect(rendered.result.current.state.status).toBe("loaded"));

    const requestDuringSave = vi
      .fn<ApiRequest>()
      .mockReturnValueOnce(staleLoad.promise)
      .mockResolvedValueOnce(jsonResult(savedProfile));
    session.request = requestDuringSave;
    rendered.rerender();
    await waitFor(() => expect(requestDuringSave).toHaveBeenCalledOnce());

    let saveResult!: Promise<boolean>;
    act(() => {
      saveResult = rendered.result.current.save(input({ fullName: savedProfile.fullName }));
    });
    await waitFor(() => expect(refresh).toHaveBeenCalledOnce());
    await act(async () => {
      staleLoad.resolve(jsonResult(profile));
    });
    expect(rendered.result.current.state).toEqual({
      status: "loaded",
      profile: savedProfile,
      saveStatus: "saving",
    });

    await act(async () => {
      refreshCompletion.resolve();
      expect(await saveResult).toBe(true);
    });

    const refreshedProfile = { ...savedProfile, supplierName: "Updated supplier" };
    const laterBody = deferred<Profile>();
    const laterResponse = jsonResult(refreshedProfile);
    if (laterResponse.kind !== "success") throw new Error("Expected a successful response");
    vi.spyOn(laterResponse.response, "json").mockReturnValue(laterBody.promise);
    const laterRequest = vi.fn<ApiRequest>().mockResolvedValue(laterResponse);
    session.request = laterRequest;
    rendered.rerender();

    await waitFor(() => expect(laterRequest).toHaveBeenCalledOnce());
    expect(rendered.result.current.state).toEqual({
      status: "loaded",
      profile: savedProfile,
      saveStatus: "saved",
    });
    await act(async () => {
      laterBody.resolve(refreshedProfile);
    });
    expect(rendered.result.current.state).toEqual({
      status: "loaded",
      profile: refreshedProfile,
      saveStatus: "saved",
    });
  });

  it("preserves the loaded profile and reports a safe save error on failure", async () => {
    request
      .mockResolvedValueOnce(jsonResult(profile))
      .mockResolvedValueOnce({ kind: "access-denied" });
    const { result } = renderHook(() => useProfile());
    await waitFor(() => expect(result.current.state.status).toBe("loaded"));

    await act(async () => {
      expect(await result.current.save(input({ fullName: "Draft name" }))).toBe(false);
    });

    expect(result.current.state).toEqual({
      status: "loaded",
      profile,
      saveStatus: "error",
    });
    expect(refresh).not.toHaveBeenCalled();
  });

  it("moves from saving to reporting-cycle without replacing the profile or refreshing", async () => {
    const saveCompletion = deferred<ApiRequestResult>();
    request.mockResolvedValueOnce(jsonResult(profile)).mockReturnValueOnce(saveCompletion.promise);
    const { result } = renderHook(() => useProfile());
    await waitFor(() => expect(result.current.state.status).toBe("loaded"));

    let saveResult!: Promise<boolean>;
    act(() => {
      saveResult = result.current.save(
        input({
          fullName: "Draft name",
          managerPositionId: "018f09e0-7c21-7a12-9c4e-1f41d80e147f",
        }),
      );
    });
    expect(result.current.state).toEqual({
      status: "loaded",
      profile,
      saveStatus: "saving",
    });

    await act(async () => {
      saveCompletion.resolve(
        jsonResult(
          { code: "REPORTING_CYCLE", message: "detail", path: "/api/profile", status: 409 },
          409,
        ),
      );
      expect(await saveResult).toBe(false);
    });

    expect(result.current.state).toEqual({
      status: "loaded",
      profile,
      saveStatus: "reporting-cycle",
    });
    expect(refresh).not.toHaveBeenCalled();
  });
});
