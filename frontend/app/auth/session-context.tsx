import { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState, type ReactNode } from "react";

import {
  apiRequest,
  loadCsrf,
  loadSession,
  type ApiRequestResult,
  type CsrfState,
  type SessionState,
} from "./session";

type SessionStatus = "loading" | "ready" | "error" | "access-denied";

type SessionContextValue = {
  status: SessionStatus;
  session: SessionState;
  csrf: CsrfState | null;
  refresh: () => Promise<void>;
  dismissAccessDenied: () => void;
  request: (input: RequestInfo | URL, init?: RequestInit) => Promise<ApiRequestResult>;
};

const SessionContext = createContext<SessionContextValue | undefined>(undefined);
const anonymousSession: SessionState = { authenticated: false };

export function SessionProvider({ children }: { children: ReactNode }) {
  const [status, setStatus] = useState<SessionStatus>("loading");
  const [session, setSession] = useState<SessionState>(anonymousSession);
  const [csrf, setCsrf] = useState<CsrfState | null>(null);
  const requestCsrf = useRef<CsrfState | null>(null);

  const refresh = useCallback(async () => {
    setStatus((current) => current === "ready" ? current : "loading");
    try {
      const [nextSession, nextCsrf] = await Promise.all([loadSession(), loadCsrf()]);
      setSession(nextSession);
      // Credential rotation updates transport state without invalidating
      // consumers' data-loading effects through a new request identity.
      requestCsrf.current = nextCsrf;
      setCsrf(nextCsrf);
      setStatus("ready");
    } catch {
      setSession(anonymousSession);
      requestCsrf.current = null;
      setCsrf(null);
      setStatus("error");
    }
  }, []);

  useEffect(() => {
    void Promise.resolve().then(refresh);
  }, [refresh]);

  const dismissAccessDenied = useCallback(() => {
    setStatus("ready");
  }, []);

  const request = useCallback(
    async (input: RequestInfo | URL, init: RequestInit = {}) => {
      const result = await apiRequest(input, init, requestCsrf.current ?? undefined);
      if (result.kind === "anonymous") {
        setSession(anonymousSession);
        requestCsrf.current = null;
        setCsrf(null);
        setStatus("ready");
      } else if (result.kind === "access-denied") {
        setStatus("access-denied");
      }
      return result;
    },
    [],
  );

  const value = useMemo(
    () => ({ status, session, csrf, refresh, dismissAccessDenied, request }),
    [csrf, dismissAccessDenied, refresh, request, session, status],
  );

  return <SessionContext.Provider value={value}>{children}</SessionContext.Provider>;
}

export function useSession(): SessionContextValue {
  const context = useContext(SessionContext);
  if (!context) {
    throw new Error("useSession must be used within a SessionProvider");
  }
  return context;
}
