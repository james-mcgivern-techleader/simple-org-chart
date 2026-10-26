import { decodeSetupState, type SetupState } from "../features/setup/model";

export type LocalRole = "USER" | "ADMIN";

export type AnonymousSession = {
  authenticated: false;
};

export type AuthenticatedSession = {
  authenticated: true;
  profileComplete: boolean;
  user: {
    id: string;
    fullName: string;
    email: string;
    roles: LocalRole[];
  };
  setup?: SetupState;
};

export type SessionState = AnonymousSession | AuthenticatedSession;

export type CsrfState = {
  parameterName: string;
  headerName: string;
  token: string;
};

export type ApiRequestResult =
  | { kind: "success"; response: Response }
  | { kind: "anonymous" }
  | { kind: "access-denied" };

export type ApiRequest = (
  input: RequestInfo | URL,
  init?: RequestInit,
) => Promise<ApiRequestResult>;

const anonymousSession: AnonymousSession = { authenticated: false };

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null;
}

function isNonEmptyString(value: unknown): value is string {
  return typeof value === "string" && value.trim().length > 0;
}

function isLocalRole(value: unknown): value is LocalRole {
  return value === "USER" || value === "ADMIN";
}

function decodeSession(value: unknown): SessionState | null {
  if (!isRecord(value)) {
    return null;
  }
  if (value.authenticated === false) {
    return anonymousSession;
  }
  if (!isRecord(value.user)) {
    return null;
  }
  const { id, fullName, email, roles } = value.user;
  if (
    value.authenticated !== true ||
    typeof value.profileComplete !== "boolean" ||
    !isNonEmptyString(id) ||
    !isNonEmptyString(fullName) ||
    !isNonEmptyString(email) ||
    !Array.isArray(roles) ||
    roles.length === 0 ||
    !roles.every(isLocalRole)
  ) {
    return null;
  }
  const setup = value.setup === undefined ? undefined : decodeSetupState(value.setup);
  if (value.setup !== undefined && setup === null) {
    return null;
  }
  return {
    authenticated: true,
    profileComplete: value.profileComplete,
    user: { id, fullName, email, roles },
    ...(setup ? { setup } : {}),
  };
}

function decodeCsrf(value: unknown): CsrfState {
  if (!isRecord(value)) {
    throw new Error("Invalid CSRF response");
  }
  const { parameterName, headerName, token } = value;
  if (!isNonEmptyString(parameterName) || !isNonEmptyString(headerName) || !isNonEmptyString(token)) {
    throw new Error("Invalid CSRF response");
  }
  return { parameterName, headerName, token };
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
  const session = decodeSession(value);
  if (session === null) throw new Error("Invalid session response");
  return session;
}

export async function loadCsrf(): Promise<CsrfState> {
  const { status, value } = await getJson("/api/csrf");
  if (status !== 200) {
    throw new Error("Unable to load CSRF state");
  }
  return decodeCsrf(value);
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
  if (csrf && isSameOrigin(request) && !["GET", "HEAD", "OPTIONS", "TRACE"].includes(request.method)) {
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
