import { fireEvent, screen, waitFor } from "@testing-library/react";
import { useEffect, useRef, type ReactElement } from "react";
import { afterEach, describe, expect, it, vi } from "vitest";

import { AuthBoundary } from "./auth-boundary";
import { SessionProvider, useSession } from "./session-context";
import { renderWithTheme } from "../test/render";
import { emptyProfileDocument } from "../features/profile/test-profile-document";

const authenticatedPayload = {
  authenticated: true,
  profileComplete: true,
  user: {
    id: "d2fd8379-190a-4991-a413-0d3da20a2816",
    fullName: "Ada Lovelace",
    email: "ada@example.com",
    roles: ["USER", "ADMIN"],
  },
};

const jobRoleId = "018f09e0-7c21-7a12-9c4e-1f41d80e147b";

function jsonResponse(payload: unknown, status = 200): Response {
  return new Response(JSON.stringify(payload), {
    status,
    headers: {
      "Content-Type": "application/json",
      ETag: '"profile-aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"',
    },
  });
}

function renderAuthBoundary(children: ReactElement = <p>Authenticated content</p>) {
  return renderWithTheme(
    <SessionProvider>
      <AuthBoundary>{children}</AuthBoundary>
    </SessionProvider>,
  );
}

function openAccountMenu(): HTMLElement {
  fireEvent.click(screen.getByRole("button", { name: "Ada Lovelace" }));
  return screen.getByRole("menuitem", { name: "Log out" });
}

function DenialTrigger(): ReactElement {
  const { request, status } = useSession();
  const requested = useRef(false);

  useEffect(() => {
    if (status === "ready" && !requested.current) {
      requested.current = true;
      void request("/api/users", { method: "POST" });
    }
  }, [request, status]);

  return <p>Authenticated content</p>;
}

function SignOutTrigger(): ReactElement {
  const { request, status } = useSession();
  const requested = useRef(false);

  useEffect(() => {
    if (status === "ready" && !requested.current) {
      requested.current = true;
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
      vi.fn((path: string) =>
        Promise.resolve(
          path === "/api/session"
            ? jsonResponse({ authenticated: false })
            : jsonResponse({
                parameterName: "_csrf",
                headerName: "X-XSRF-TOKEN",
                token: "csrf-value",
              }),
        ),
      ),
    );

    renderAuthBoundary();

    expect(
      await screen.findByRole("heading", { name: "Welcome to Simple Org Chart" }),
    ).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Log in" })).toHaveAttribute(
      "href",
      "/oauth2/authorization/simple-org-chart",
    );
  });

  it("shows a safe login error without revealing query-string details", async () => {
    window.history.replaceState({}, "", "/?loginError=provider-token-detail");
    vi.stubGlobal(
      "fetch",
      vi.fn((path: string) =>
        Promise.resolve(
          path === "/api/session"
            ? jsonResponse({ authenticated: false })
            : jsonResponse({
                parameterName: "_csrf",
                headerName: "X-XSRF-TOKEN",
                token: "csrf-value",
              }),
        ),
      ),
    );

    renderAuthBoundary();

    expect(
      await screen.findByText("We could not sign you in. Please try again."),
    ).toBeInTheDocument();
    expect(screen.queryByText("provider-token-detail")).toBeNull();
  });

  it("shows the authenticated shell and posts logout with the server CSRF parameter", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn((path: string) =>
        Promise.resolve(
          path === "/api/session"
            ? jsonResponse(authenticatedPayload)
            : jsonResponse({
                parameterName: "_csrf",
                headerName: "X-XSRF-TOKEN",
                token: "csrf-value",
              }),
        ),
      ),
    );

    renderAuthBoundary();

    expect(await screen.findByText("Ada Lovelace")).toBeInTheDocument();
    expect(screen.getByText("ADMIN")).toBeInTheDocument();
    expect(screen.getByText("Authenticated content")).toBeInTheDocument();
    const logout = openAccountMenu();
    expect(logout).toHaveAttribute("form", "app-shell-logout");
    const form = document.querySelector("#app-shell-logout");
    expect(form).toHaveAttribute("action", "/logout");
    expect(form).toHaveAttribute("method", "post");
    expect(form?.querySelector('input[name="_csrf"]')).toHaveAttribute("value", "csrf-value");
  });

  it("holds waiting users inside the authenticated shell and suppresses route content", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn((path: string) =>
        Promise.resolve(
          path === "/api/session"
            ? jsonResponse({
                ...authenticatedPayload,
                profileComplete: false,
                setup: { access: "WAITING" },
              })
            : jsonResponse({
                parameterName: "_csrf",
                headerName: "X-XSRF-TOKEN",
                token: "csrf-value",
              }),
        ),
      ),
    );

    renderAuthBoundary();

    expect(
      await screen.findByText(
        "This application is being configured. Please speak to your administrator.",
      ),
    ).toBeInTheDocument();
    expect(screen.queryByText("Authenticated content")).toBeNull();
    expect(openAccountMenu()).toBeInTheDocument();
  });

  it("routes the setup owner to the resumable wizard and suppresses route content", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn((input: RequestInfo | URL) => {
        const path = input instanceof Request ? new URL(input.url).pathname : input.toString();
        if (path === "/api/session") {
          return Promise.resolve(
            jsonResponse({
              ...authenticatedPayload,
              profileComplete: false,
              setup: { access: "OWNER", step: "JOB_ROLE" },
            }),
          );
        }
        if (path === "/api/csrf") {
          return Promise.resolve(
            jsonResponse({
              parameterName: "_csrf",
              headerName: "X-XSRF-TOKEN",
              token: "csrf-value",
            }),
          );
        }
        if (path === "/api/profile") {
          return Promise.resolve(
            jsonResponse({
              ...authenticatedPayload.user,
              positionId: null,
              managerPositionId: null,
              teamId: null,
              jobRoleId: null,
              supplierName: null,
              profile: emptyProfileDocument,
            }),
          );
        }
        if (
          path === "/api/teams" ||
          path === "/api/job-roles" ||
          path === "/api/position-options"
        ) {
          return Promise.resolve(jsonResponse([]));
        }
        return Promise.resolve(jsonResponse({}, 404));
      }),
    );

    renderAuthBoundary();

    expect(
      await screen.findByRole("heading", { name: "Set up your organisation" }),
    ).toBeInTheDocument();
    expect(screen.getByRole("textbox", { name: "Job role name" })).toBeInTheDocument();
    expect(screen.queryByText("Authenticated content")).toBeNull();
    expect(openAccountMenu()).toBeInTheDocument();
  });

  it("renders normal route content when setup is complete", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn((path: string) =>
        Promise.resolve(
          path === "/api/session"
            ? jsonResponse({
                ...authenticatedPayload,
                setup: { access: "OWNER", step: "COMPLETE", jobRoleId },
              })
            : jsonResponse({
                parameterName: "_csrf",
                headerName: "X-XSRF-TOKEN",
                token: "csrf-value",
              }),
        ),
      ),
    );

    renderAuthBoundary();

    expect(await screen.findByText("Authenticated content")).toBeInTheDocument();
    expect(screen.queryByText("Setup in progress")).toBeNull();
  });

  it("gates an incomplete profile and suppresses the requested route", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn((input: RequestInfo | URL) => {
        const path = input instanceof Request ? new URL(input.url).pathname : input.toString();
        if (path === "/api/session") {
          return Promise.resolve(jsonResponse({ ...authenticatedPayload, profileComplete: false }));
        }
        if (path === "/api/csrf") {
          return Promise.resolve(
            jsonResponse({
              parameterName: "_csrf",
              headerName: "X-XSRF-TOKEN",
              token: "csrf-value",
            }),
          );
        }
        if (path === "/api/profile") {
          return Promise.resolve(
            jsonResponse({
              ...authenticatedPayload.user,
              positionId: null,
              managerPositionId: null,
              teamId: null,
              jobRoleId: null,
              supplierName: null,
              profile: emptyProfileDocument,
            }),
          );
        }
        if (path === "/api/teams") return Promise.resolve(jsonResponse([]));
        if (path === "/api/position-options") return Promise.resolve(jsonResponse([]));
        if (path === "/api/job-roles") {
          return Promise.resolve(jsonResponse([{ id: jobRoleId, name: "Engineer" }]));
        }
        return Promise.resolve(jsonResponse({}, 404));
      }),
    );

    renderAuthBoundary();

    expect(
      await screen.findByRole("heading", { name: "Complete your profile" }),
    ).toBeInTheDocument();
    expect(screen.queryByText("Authenticated content")).toBeNull();
    expect(openAccountMenu()).toBeInTheDocument();
  });

  it("reveals the originally requested content after a successful no-change save", async () => {
    let sessionLoads = 0;
    vi.stubGlobal(
      "fetch",
      vi.fn((input: RequestInfo | URL) => {
        const request =
          input instanceof Request
            ? input
            : new Request(new URL(input.toString(), window.location.href));
        const path = new URL(request.url, window.location.href).pathname;
        if (path === "/api/session") {
          sessionLoads += 1;
          return Promise.resolve(
            jsonResponse({
              ...authenticatedPayload,
              profileComplete: sessionLoads > 1,
            }),
          );
        }
        if (path === "/api/csrf") {
          return Promise.resolve(
            jsonResponse({
              parameterName: "_csrf",
              headerName: "X-XSRF-TOKEN",
              token: "csrf-value",
            }),
          );
        }
        if (path === "/api/profile") {
          return Promise.resolve(
            jsonResponse({
              ...authenticatedPayload.user,
              positionId: null,
              managerPositionId: null,
              teamId: null,
              jobRoleId: null,
              supplierName: null,
              profile: emptyProfileDocument,
            }),
          );
        }
        if (path === "/api/teams") return Promise.resolve(jsonResponse([]));
        if (path === "/api/position-options") return Promise.resolve(jsonResponse([]));
        if (path === "/api/job-roles") {
          return Promise.resolve(jsonResponse([{ id: jobRoleId, name: "Engineer" }]));
        }
        return Promise.resolve(jsonResponse({}, 404));
      }),
    );

    renderAuthBoundary();
    const role = await screen.findByRole("combobox", { name: "Job role" });
    fireEvent.focus(role);
    fireEvent.change(role, { target: { value: "Eng" } });
    fireEvent.click(await screen.findByRole("option", { name: "Engineer" }));
    fireEvent.click(await screen.findByRole("button", { name: "Complete profile" }));

    expect(await screen.findByText("Authenticated content")).toBeInTheDocument();
    expect(screen.queryByRole("heading", { name: "Complete your profile" })).toBeNull();
  });

  it("releases a waiting user when Check again observes completed setup", async () => {
    let sessionLoads = 0;
    vi.stubGlobal(
      "fetch",
      vi.fn((path: string) => {
        if (path === "/api/session") {
          sessionLoads += 1;
          return Promise.resolve(
            jsonResponse(
              sessionLoads === 1
                ? { ...authenticatedPayload, setup: { access: "WAITING" } }
                : authenticatedPayload,
            ),
          );
        }
        return Promise.resolve(
          jsonResponse({
            parameterName: "_csrf",
            headerName: "X-XSRF-TOKEN",
            token: `csrf-${sessionLoads}`,
          }),
        );
      }),
    );

    renderAuthBoundary();
    fireEvent.click(await screen.findByRole("button", { name: "Check again" }));

    expect(await screen.findByText("Authenticated content")).toBeInTheDocument();
    expect(screen.queryByText("Setup in progress")).toBeNull();
  });

  it("keeps an authenticated waiting session and logout after a transient refresh failure", async () => {
    let failSessionRefresh = false;
    vi.stubGlobal(
      "fetch",
      vi.fn((path: string) => {
        if (failSessionRefresh && path === "/api/session") {
          return Promise.resolve(new Response(null, { status: 503 }));
        }
        return Promise.resolve(
          path === "/api/session"
            ? jsonResponse({ ...authenticatedPayload, setup: { access: "WAITING" } })
            : jsonResponse({
                parameterName: "_csrf",
                headerName: "X-XSRF-TOKEN",
                token: "csrf-value",
              }),
        );
      }),
    );

    renderAuthBoundary();
    const checkAgain = await screen.findByRole("button", { name: "Check again" });
    failSessionRefresh = true;
    fireEvent.click(checkAgain);

    expect(await screen.findByRole("alert")).toHaveTextContent(
      "We couldn’t check the setup status",
    );
    expect(
      screen.getByText("This application is being configured. Please speak to your administrator."),
    ).toBeInTheDocument();
    expect(openAccountMenu()).toBeInTheDocument();
  });

  it("keeps permitted authenticated content available when a request is denied", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn((path: string) =>
        Promise.resolve(
          path === "/api/session"
            ? jsonResponse(authenticatedPayload)
            : path === "/api/csrf"
              ? jsonResponse({
                  parameterName: "_csrf",
                  headerName: "X-XSRF-TOKEN",
                  token: "csrf-value",
                })
              : new Response(null, { status: 403 }),
        ),
      ),
    );

    renderAuthBoundary(<DenialTrigger />);

    expect(await screen.findByRole("alert")).toHaveTextContent("You do not have permission");
    expect(screen.getByText("Ada Lovelace")).toBeInTheDocument();
    expect(openAccountMenu()).toBeInTheDocument();
    expect(screen.getByText("Authenticated content")).toBeInTheDocument();
    fireEvent.keyDown(screen.getByRole("menu"), { key: "Escape" });
    fireEvent.click(screen.getByRole("button", { name: "Dismiss" }));
    await waitFor(() => expect(screen.queryByRole("alert")).toBeNull());
    expect(screen.getByText("Authenticated content")).toBeInTheDocument();
  });

  it("renders the anonymous landing after an authenticated request receives 401", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn((path: string) =>
        Promise.resolve(
          path === "/api/session"
            ? jsonResponse(authenticatedPayload)
            : path === "/api/csrf"
              ? jsonResponse({
                  parameterName: "_csrf",
                  headerName: "X-XSRF-TOKEN",
                  token: "csrf-value",
                })
              : new Response(null, { status: 401 }),
        ),
      ),
    );

    renderAuthBoundary(<SignOutTrigger />);

    expect(
      await screen.findByRole("heading", { name: "Welcome to Simple Org Chart" }),
    ).toBeInTheDocument();
    expect(screen.queryByText("Ada Lovelace")).toBeNull();
  });
});
