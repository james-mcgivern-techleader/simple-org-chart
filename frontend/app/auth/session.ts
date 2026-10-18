export type LocalRole = "USER" | "ADMIN";

export type AnonymousSession = {
  authenticated: false;
};

export type AuthenticatedSession = {
  authenticated: true;
  user: {
    id: string;
    fullName: string;
    email: string;
    roles: LocalRole[];
  };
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

function decodeSession(value: unknown): SessionState {
  if (!isRecord(value)) {
    return anonymousSession;
  }
  if (value.authenticated === false) {
    return anonymousSession;
  }
  if (!isRecord(value.user)) {
    return anonymousSession;
  }
  const { id, fullName, email, roles } = value.user;
  if (
    value.authenticated !== true ||
    !isNonEmptyString(id) ||
    !isNonEmptyString(fullName) ||
    !isNonEmptyString(email) ||
    !Array.isArray(roles) ||
    roles.length === 0 ||
    !roles.every(isLocalRole)
  ) {
    return anonymousSession;
  }
  return { authenticated: true, user: { id, fullName, email, roles } };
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
  try {
    const { status, value } = await getJson("/api/session");
    return status === 200 ? decodeSession(value) : anonymousSession;
  } catch {
    return anonymousSession;
  }
}

export async function loadCsrf(): Promise<CsrfState> {
  const { status, value } = await getJson("/api/csrf");
  if (status !== 200) {
    throw new Error("Unable to load CSRF state");
  }
  return decodeCsrf(value);
}

function headersFor(init: RequestInit, csrf?: Pick<CsrfState, "headerName" | "token">): HeadersInit | undefined {
  const method = (init.method ?? "GET").toUpperCase();
  const headers = init.headers instanceof Headers
    ? Object.fromEntries(init.headers.entries())
    : Array.isArray(init.headers)
      ? Object.fromEntries(init.headers)
      : { ...init.headers };
  if (csrf && !["GET", "HEAD", "OPTIONS", "TRACE"].includes(method)) {
    headers[csrf.headerName] = csrf.token;
  }
  return Object.keys(headers).length > 0 ? headers : undefined;
}

export async function apiRequest(
  input: RequestInfo | URL,
  init: RequestInit = {},
  csrf?: Pick<CsrfState, "headerName" | "token">,
): Promise<ApiRequestResult> {
  const headers = headersFor(init, csrf);
  const response = await fetch(input, {
    ...init,
    credentials: "same-origin",
    ...(headers ? { headers } : {}),
  });
  if (response.status === 401) {
    return { kind: "anonymous" };
  }
  if (response.status === 403) {
    return { kind: "access-denied" };
  }
  return { kind: "success", response };
}
