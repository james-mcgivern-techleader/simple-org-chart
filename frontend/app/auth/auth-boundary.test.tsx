import { screen, waitFor } from "@testing-library/react";
import { useEffect, type ReactElement } from "react";
import { afterEach, describe, expect, it, vi } from "vitest";

import { AuthBoundary } from "./auth-boundary";
import { SessionProvider, useSession } from "./session-context";
import { renderWithTheme } from "../test/render";

const authenticatedPayload = {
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

function renderAuthBoundary(children: ReactElement = <p>Authenticated content</p>) {
  return renderWithTheme(
    <SessionProvider>
      <AuthBoundary>{children}</AuthBoundary>
    </SessionProvider>,
  );
}

function DenialTrigger(): ReactElement {
  const { request, status } = useSession();

  useEffect(() => {
    if (status === "ready") {
      void request("/api/users", { method: "POST" });
    }
  }, [request, status]);

  return <p>Authenticated content</p>;
}

describe("AuthBoundary", () => {
  afterEach(() => {
    vi.restoreAllMocks();
    vi.unstubAllGlobals();
    window.history.replaceState({}, "", "/");
  });

  it("shows progress while the local session is loading", () => {
    vi.stubGlobal("fetch", vi.fn().mockReturnValue(new Promise(() => undefined)));

    renderAuthBoundary();

    expect(screen.getByRole("progressbar", { name: "Loading session" })).toBeInTheDocument();
  });

  it("shows a public landing page with a login link to Spring Security", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn((path: string) => Promise.resolve(
        path === "/api/session"
          ? jsonResponse({ authenticated: false })
          : jsonResponse({ parameterName: "_csrf", headerName: "X-XSRF-TOKEN", token: "csrf-value" }),
      )),
    );

    renderAuthBoundary();

    expect(await screen.findByRole("heading", { name: "Welcome to Simple Org Chart" })).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Log in" })).toHaveAttribute(
      "href",
      "/oauth2/authorization/simple-org-chart",
    );
  });

  it("shows a safe login error without revealing query-string details", async () => {
    window.history.replaceState({}, "", "/?loginError=provider-token-detail");
    vi.stubGlobal(
      "fetch",
      vi.fn((path: string) => Promise.resolve(
        path === "/api/session"
          ? jsonResponse({ authenticated: false })
          : jsonResponse({ parameterName: "_csrf", headerName: "X-XSRF-TOKEN", token: "csrf-value" }),
      )),
    );

    renderAuthBoundary();

    expect(await screen.findByText("We could not sign you in. Please try again.")).toBeInTheDocument();
    expect(screen.queryByText("provider-token-detail")).toBeNull();
  });

  it("shows the authenticated shell and posts logout with the server CSRF parameter", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn((path: string) => Promise.resolve(
        path === "/api/session"
          ? jsonResponse(authenticatedPayload)
          : jsonResponse({ parameterName: "_csrf", headerName: "X-XSRF-TOKEN", token: "csrf-value" }),
      )),
    );

    renderAuthBoundary();

    expect(await screen.findByText("Ada Lovelace")).toBeInTheDocument();
    expect(screen.getByText("ADMIN")).toBeInTheDocument();
    expect(screen.getByText("Authenticated content")).toBeInTheDocument();
    const form = screen.getByRole("button", { name: "Log out" }).closest("form");
    expect(form).toHaveAttribute("action", "/logout");
    expect(form).toHaveAttribute("method", "post");
    expect(form?.querySelector('input[name="_csrf"]')).toHaveAttribute("value", "csrf-value");
  });

  it("keeps the authenticated shell when a request is denied", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn((path: string) => Promise.resolve(
        path === "/api/session"
          ? jsonResponse(authenticatedPayload)
          : path === "/api/csrf"
            ? jsonResponse({ parameterName: "_csrf", headerName: "X-XSRF-TOKEN", token: "csrf-value" })
            : new Response(null, { status: 403 }),
      )),
    );

    renderAuthBoundary(<DenialTrigger />);

    expect(await screen.findByRole("heading", { name: "Access denied" })).toBeInTheDocument();
    expect(screen.getByText("Ada Lovelace")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Log out" })).toBeInTheDocument();
    await waitFor(() => expect(screen.queryByText("Authenticated content")).toBeNull());
  });
});
