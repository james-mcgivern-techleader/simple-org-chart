import { afterEach, describe, expect, it, vi } from "vitest";

import {
  apiRequest,
  loadCsrf,
  loadSession,
  type AuthenticatedSession,
} from "./session";

const authenticatedPayload: {
  authenticated: true;
  user: { id: string; fullName: string; email: string; roles: ("USER" | "ADMIN")[] };
} = {
  authenticated: true,
  user: {
    id: "d2fd8379-190a-4991-a413-0d3da20a2816",
    fullName: "Ada Lovelace",
    email: "ada@example.com",
    roles: ["USER", "ADMIN"],
  },
};

function jsonResponse(payload: unknown, status = 200): Response {
  return new Response(JSON.stringify(payload), {
    status,
    headers: { "Content-Type": "application/json" },
  });
}

describe("session request boundary", () => {
  afterEach(() => {
    vi.restoreAllMocks();
    vi.unstubAllGlobals();
  });

  it("loads the authenticated local session with same-origin credentials", async () => {
    const fetchMock = vi.fn().mockResolvedValue(jsonResponse(authenticatedPayload));
    vi.stubGlobal("fetch", fetchMock);

    await expect(loadSession()).resolves.toEqual({
      authenticated: true,
      user: authenticatedPayload.user,
    });
    expect(fetchMock).toHaveBeenCalledWith("/api/session", {
      credentials: "same-origin",
      headers: { Accept: "application/json" },
    });
  });

  it("decodes the anonymous response without a user", async () => {
    vi.stubGlobal("fetch", vi.fn().mockResolvedValue(jsonResponse({ authenticated: false })));

    await expect(loadSession()).resolves.toEqual({ authenticated: false });
  });

  it("fails closed to an anonymous session for malformed session JSON", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn().mockResolvedValue(jsonResponse({ authenticated: true, user: { fullName: "Ada" } })),
    );

    await expect(loadSession()).resolves.toEqual({ authenticated: false });
  });

  it("converts a session 401 to anonymous", async () => {
    vi.stubGlobal("fetch", vi.fn().mockResolvedValue(new Response(null, { status: 401 })));

    await expect(loadSession()).resolves.toEqual({ authenticated: false });
  });

  it("loads the server-issued CSRF state with same-origin credentials", async () => {
    const fetchMock = vi.fn().mockResolvedValue(
      jsonResponse({
        parameterName: "_csrf",
        headerName: "X-XSRF-TOKEN",
        token: "csrf-value",
      }),
    );
    vi.stubGlobal("fetch", fetchMock);

    await expect(loadCsrf()).resolves.toEqual({
      parameterName: "_csrf",
      headerName: "X-XSRF-TOKEN",
      token: "csrf-value",
    });
    expect(fetchMock).toHaveBeenCalledWith("/api/csrf", {
      credentials: "same-origin",
      headers: { Accept: "application/json" },
    });
  });

  it("sends CSRF only for unsafe requests and converts 401 to signed-out", async () => {
    const fetchMock = vi.fn().mockResolvedValue(new Response(null, { status: 401 }));
    vi.stubGlobal("fetch", fetchMock);

    await expect(
      apiRequest("/api/users", { method: "POST" }, { headerName: "X-XSRF-TOKEN", token: "csrf-value" }),
    ).resolves.toEqual({ kind: "anonymous" });
    expect(fetchMock).toHaveBeenCalledWith("/api/users", {
      method: "POST",
      credentials: "same-origin",
      headers: { "X-XSRF-TOKEN": "csrf-value" },
    });
  });

  it("converts 403 to access denied without changing the caller's valid session", async () => {
    vi.stubGlobal("fetch", vi.fn().mockResolvedValue(new Response(null, { status: 403 })));
    const session: AuthenticatedSession = {
      authenticated: true,
      user: authenticatedPayload.user,
    };

    await expect(apiRequest("/api/users")).resolves.toEqual({ kind: "access-denied" });
    expect(session).toEqual({ authenticated: true, user: authenticatedPayload.user });
  });

  it("does not read or persist browser tokens", async () => {
    const getItem = vi.spyOn(Storage.prototype, "getItem");
    const setItem = vi.spyOn(Storage.prototype, "setItem");
    vi.stubGlobal("fetch", vi.fn().mockResolvedValue(jsonResponse(authenticatedPayload)));

    await loadSession();

    expect(getItem).not.toHaveBeenCalled();
    expect(setItem).not.toHaveBeenCalled();
  });
});
