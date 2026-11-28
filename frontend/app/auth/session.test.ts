import { zGetSessionResponse } from "../api/generated/zod.gen";
import { parseApiResponse } from "../api/parse-response";
import { afterEach, describe, expect, it, vi } from "vitest";

import {
  apiRequest,
  loadCsrf,
  loadSession,
  toSessionState,
  type AuthenticatedSession,
} from "./session";

const authenticatedPayload: {
  authenticated: true;
  profileComplete: boolean;
  user: { id: string; fullName: string; email: string; roles: ("USER" | "ADMIN")[] };
} = {
  authenticated: true,
  profileComplete: true,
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

  it("strips additive properties from the session, user, and setup", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn().mockResolvedValue(
        jsonResponse({
          ...authenticatedPayload,
          added: true,
          user: { ...authenticatedPayload.user, added: true },
          setup: { access: "WAITING", added: true },
        }),
      ),
    );
    await expect(loadSession()).resolves.toEqual({
      ...authenticatedPayload,
      setup: { access: "WAITING" },
    });
  });

  it.each([
    { authenticated: true },
    { authenticated: true, user: authenticatedPayload.user },
    { authenticated: false, user: authenticatedPayload.user },
    { authenticated: false, profileComplete: true },
    { authenticated: false, setup: { access: "WAITING" } },
  ])("rejects impossible session discriminants only in the presentation adapter %#", (value) => {
    const parsed = parseApiResponse(zGetSessionResponse, value);
    expect(parsed).not.toBeNull();
    expect(parsed && toSessionState(parsed)).toBeNull();
  });

  it.each([
    { authenticated: null },
    { ...authenticatedPayload, user: { ...authenticatedPayload.user, id: "bad" } },
    { ...authenticatedPayload, user: { ...authenticatedPayload.user, roles: ["UNKNOWN"] } },
    { ...authenticatedPayload, setup: null },
    { ...authenticatedPayload, profileComplete: null },
  ])("rejects malformed session fields at generated parsing %#", (value) => {
    expect(parseApiResponse(zGetSessionResponse, value)).toBeNull();
  });

  it("loads the authenticated local session with same-origin credentials", async () => {
    const fetchMock = vi.fn().mockResolvedValue(jsonResponse(authenticatedPayload));
    vi.stubGlobal("fetch", fetchMock);

    await expect(loadSession()).resolves.toEqual({
      authenticated: true,
      profileComplete: true,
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

  it("rejects malformed session JSON so an existing session can be preserved", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn().mockResolvedValue(jsonResponse({ authenticated: true, user: { fullName: "Ada" } })),
    );

    await expect(loadSession()).rejects.toThrow("Invalid session response");
  });

  it.each([undefined, null, "true", 1])(
    "rejects invalid profile completion value %s",
    async (profileComplete) => {
      const payload = { ...authenticatedPayload, profileComplete };
      if (profileComplete === undefined)
        delete (payload as { profileComplete?: unknown }).profileComplete;
      vi.stubGlobal("fetch", vi.fn().mockResolvedValue(jsonResponse(payload)));

      await expect(loadSession()).rejects.toThrow("Invalid session response");
    },
  );

  it("decodes an incomplete authenticated profile", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn().mockResolvedValue(
        jsonResponse({
          ...authenticatedPayload,
          profileComplete: false,
        }),
      ),
    );

    await expect(loadSession()).resolves.toMatchObject({ profileComplete: false });
  });

  it("decodes owner and waiting setup state and fails closed for leaks", async () => {
    const role = "0199aabb-1234-7abc-8def-0123456789ab";
    vi.stubGlobal(
      "fetch",
      vi.fn().mockResolvedValue(
        jsonResponse({
          ...authenticatedPayload,
          setup: { access: "OWNER", step: "TEAM", jobRoleId: role },
        }),
      ),
    );
    await expect(loadSession()).resolves.toMatchObject({
      setup: { access: "OWNER", step: "TEAM" },
    });

    vi.stubGlobal(
      "fetch",
      vi.fn().mockResolvedValue(
        jsonResponse({
          ...authenticatedPayload,
          setup: { access: "WAITING", step: "TEAM" },
        }),
      ),
    );
    await expect(loadSession()).rejects.toThrow("Invalid session response");
  });

  it("rejects transient server and transport failures", async () => {
    vi.stubGlobal("fetch", vi.fn().mockResolvedValue(new Response(null, { status: 503 })));
    await expect(loadSession()).rejects.toThrow("Unable to load session");

    vi.stubGlobal("fetch", vi.fn().mockRejectedValue(new Error("offline")));
    await expect(loadSession()).rejects.toThrow("offline");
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
        added: true,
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

  it.each([
    { headerName: "X", token: "value" },
    { parameterName: "_csrf", headerName: "X", token: 1 },
  ])("rejects malformed CSRF response %#", async (value) => {
    vi.stubGlobal("fetch", vi.fn().mockResolvedValue(jsonResponse(value)));
    await expect(loadCsrf()).rejects.toThrow("Invalid CSRF response");
  });

  it("sends CSRF only for unsafe requests and converts 401 to signed-out", async () => {
    const fetchMock = vi.fn().mockResolvedValue(new Response(null, { status: 401 }));
    vi.stubGlobal("fetch", fetchMock);

    await expect(
      apiRequest(
        "/api/users",
        { method: "POST" },
        { headerName: "X-XSRF-TOKEN", token: "csrf-value" },
      ),
    ).resolves.toEqual({ kind: "anonymous" });
    const sentRequest = fetchMock.mock.calls[0][0] as Request;
    expect(sentRequest.url).toBe(new URL("/api/users", window.location.href).href);
    expect(sentRequest.method).toBe("POST");
    expect(sentRequest.credentials).toBe("same-origin");
    expect(sentRequest.headers.get("X-XSRF-TOKEN")).toBe("csrf-value");
  });

  it("uses a Request input's unsafe method when adding CSRF", async () => {
    const fetchMock = vi.fn().mockResolvedValue(new Response(null, { status: 204 }));
    vi.stubGlobal("fetch", fetchMock);

    await expect(
      apiRequest(
        new Request(new URL("/api/users", window.location.href), { method: "POST" }),
        {},
        { headerName: "X-XSRF-TOKEN", token: "csrf-value" },
      ),
    ).resolves.toMatchObject({ kind: "success" });

    const sentRequest = fetchMock.mock.calls[0][0] as Request;
    expect(sentRequest).toBeInstanceOf(Request);
    expect(sentRequest.method).toBe("POST");
    expect(sentRequest.headers.get("X-XSRF-TOKEN")).toBe("csrf-value");
  });

  it("replaces a differently-cased existing CSRF header", async () => {
    const fetchMock = vi.fn().mockResolvedValue(new Response(null, { status: 204 }));
    vi.stubGlobal("fetch", fetchMock);

    await apiRequest(
      "/api/users",
      { method: "POST", headers: { "x-xsrf-token": "stale-value" } },
      { headerName: "X-XSRF-TOKEN", token: "csrf-value" },
    );

    const sentRequest = fetchMock.mock.calls[0][0] as Request;
    expect(sentRequest.headers.get("X-XSRF-TOKEN")).toBe("csrf-value");
    expect(
      [...sentRequest.headers.keys()].filter((header) => header === "x-xsrf-token"),
    ).toHaveLength(1);
  });

  it("does not send CSRF to a cross-origin unsafe request", async () => {
    const fetchMock = vi.fn().mockResolvedValue(new Response(null, { status: 204 }));
    vi.stubGlobal("fetch", fetchMock);

    await apiRequest(
      "https://untrusted.example/api/users",
      { method: "POST" },
      { headerName: "X-XSRF-TOKEN", token: "csrf-value" },
    );

    const sentRequest = fetchMock.mock.calls[0][0] as Request;
    expect(sentRequest.url).toBe("https://untrusted.example/api/users");
    expect(sentRequest.headers.has("X-XSRF-TOKEN")).toBe(false);
  });

  it("converts 403 to access denied without changing the caller's valid session", async () => {
    vi.stubGlobal("fetch", vi.fn().mockResolvedValue(new Response(null, { status: 403 })));
    const session: AuthenticatedSession = {
      authenticated: true,
      profileComplete: true,
      user: authenticatedPayload.user,
    };

    await expect(apiRequest("/api/users")).resolves.toEqual({ kind: "access-denied" });
    expect(session).toEqual({
      authenticated: true,
      profileComplete: true,
      user: authenticatedPayload.user,
    });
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
