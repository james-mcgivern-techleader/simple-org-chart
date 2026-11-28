import type { CsrfResponse, SessionResponse, SessionUser } from "../api/generated/types.gen";
import { zGetCsrfResponse, zGetSessionResponse } from "../api/generated/zod.gen";
import { parseApiResponse } from "../api/parse-response";
import { toSetupState, type SetupState } from "../features/setup/model";

export type LocalRole = SessionUser["roles"][number];

export type AnonymousSession = {
  authenticated: false;
};

export type AuthenticatedSession = {
  authenticated: true;
  profileComplete: boolean;
  user: SessionUser;
  setup?: SetupState;
};

export type SessionState = AnonymousSession | AuthenticatedSession;

export type CsrfState = CsrfResponse;

export type ApiRequestResult =
  { kind: "success"; response: Response } | { kind: "anonymous" } | { kind: "access-denied" };

export type ApiRequest = (
  input: RequestInfo | URL,
  init?: RequestInit,
) => Promise<ApiRequestResult>;

const anonymousSession: AnonymousSession = { authenticated: false };

export function toSessionState(value: SessionResponse): SessionState | null {
  if (!value.authenticated) {
    return value.user === undefined &&
      value.profileComplete === undefined &&
      value.setup === undefined
      ? anonymousSession
      : null;
  }
  if (value.user === undefined || value.profileComplete === undefined) return null;
  const setup = value.setup === undefined ? undefined : toSetupState(value.setup);
  if (setup === null) return null;
  return {
    authenticated: true,
    profileComplete: value.profileComplete,
    user: value.user,
    ...(setup ? { setup } : {}),
  };
}

async function getJson(path: string): Promise<{ status: number; value: unknown }> {
  const response = await fetch(path, {
    credentials: "same-origin",
    headers: { Accept: "application/json" },
  });
  if (!response.ok) {
    return { status: response.status, value: undefined };
  }
  try {
    return { status: response.status, value: await response.json() };
  } catch {
    return { status: response.status, value: undefined };
  }
}

export async function loadSession(): Promise<SessionState> {
  const { status, value } = await getJson("/api/session");
  if (status === 401) return anonymousSession;
  if (status !== 200) throw new Error("Unable to load session");
  const parsed = parseApiResponse(zGetSessionResponse, value);
  const session = parsed && toSessionState(parsed);
  if (session === null) throw new Error("Invalid session response");
  return session;
}

export async function loadCsrf(): Promise<CsrfState> {
  const { status, value } = await getJson("/api/csrf");
  if (status !== 200) {
    throw new Error("Unable to load CSRF state");
  }
  const csrf = parseApiResponse(zGetCsrfResponse, value);
  if (csrf === null) throw new Error("Invalid CSRF response");
  return csrf;
}

function requestInput(input: RequestInfo | URL): RequestInfo | URL {
  if (input instanceof Request) {
    return input;
  }
  return new URL(input.toString(), window.location.href).toString();
}

function isSameOrigin(request: Request): boolean {
  return new URL(request.url).origin === window.location.origin;
}

export async function apiRequest(
  input: RequestInfo | URL,
  init: RequestInit = {},
  csrf?: Pick<CsrfState, "headerName" | "token">,
): Promise<ApiRequestResult> {
  const request = new Request(requestInput(input), {
    ...init,
    credentials: "same-origin",
  });
  const headers = new Headers(request.headers);
  if (
    csrf &&
    isSameOrigin(request) &&
    !["GET", "HEAD", "OPTIONS", "TRACE"].includes(request.method)
  ) {
    headers.set(csrf.headerName, csrf.token);
  }
  const response = await fetch(new Request(request, { credentials: "same-origin", headers }));
  if (response.status === 401) {
    return { kind: "anonymous" };
  }
  if (response.status === 403) {
    return { kind: "access-denied" };
  }
  return { kind: "success", response };
}
