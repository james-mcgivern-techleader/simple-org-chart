import { fireEvent, screen, waitFor, within } from "@testing-library/react";
import { MemoryRouter } from "react-router";
import { afterEach, describe, expect, it, vi } from "vitest";

import { AuthBoundary } from "../../auth/auth-boundary";
import { SessionProvider } from "../../auth/session-context";
import { renderWithTheme } from "../../test/render";
import { JobRolesPage } from "./job-roles-page";

const adminSession = {
  authenticated: true as const,
  profileComplete: true,
  user: {
    id: "018f09e0-7c21-7a12-9c4e-1f41d80e1480",
    fullName: "Admin User",
    email: "admin@example.com",
    roles: ["USER", "ADMIN"],
  },
};

const jobRoles = [
  { id: "018f09e0-7c21-7a12-9c4e-1f41d80e1482", name: "Engineer" },
  { id: "018f09e0-7c21-7a12-9c4e-1f41d80e1481", name: "Director" },
];

function jsonResponse(payload: unknown, status = 200): Response {
  return new Response(JSON.stringify(payload), {
    status,
    headers: { "Content-Type": "application/json" },
  });
}

function requestPath(input: RequestInfo | URL): string {
  if (input instanceof Request) return new URL(input.url).pathname;
  return new URL(input.toString(), window.location.href).pathname;
}

function requestMethod(input: RequestInfo | URL, init?: RequestInit): string {
  return input instanceof Request ? input.method : (init?.method ?? "GET");
}

function renderWithFetch(fetchMock: ReturnType<typeof vi.fn>): void {
  vi.stubGlobal("fetch", fetchMock);
  renderWithTheme(
    <SessionProvider>
      <AuthBoundary>
        <MemoryRouter>
          <JobRolesPage />
        </MemoryRouter>
      </AuthBoundary>
    </SessionProvider>,
  );
}

function renderJobRoles(response: Response | Promise<Response>): void {
  renderWithFetch(
    vi.fn((input: RequestInfo | URL) => {
      const path = requestPath(input);
      if (path === "/api/session") return Promise.resolve(jsonResponse(adminSession));
      if (path === "/api/csrf") {
        return Promise.resolve(
          jsonResponse({
            parameterName: "_csrf",
            headerName: "X-XSRF-TOKEN",
            token: "csrf-value",
          }),
        );
      }
      return Promise.resolve(response);
    }),
  );
}

describe("JobRolesPage", () => {
  afterEach(() => {
    vi.restoreAllMocks();
    vi.unstubAllGlobals();
  });

  it("lists job roles sorted by name with edit and delete actions", async () => {
    renderJobRoles(jsonResponse(jobRoles));

    expect(await screen.findByRole("heading", { name: "Manage job roles" })).toBeInTheDocument();
    const rows = (await screen.findAllByRole("row")).slice(1);
    expect(rows.map((row) => within(row).getAllByRole("cell")[0].textContent)).toEqual([
      "Director",
      "Engineer",
    ]);
    expect(screen.getAllByRole("button", { name: /edit/i })).toHaveLength(2);
    expect(screen.getAllByRole("button", { name: /delete/i })).toHaveLength(2);
  });

  it("does not load the catalogue for a non-admin", async () => {
    const fetchMock = vi.fn((input: RequestInfo | URL) => {
      const path = requestPath(input);
      if (path === "/api/session") {
        return Promise.resolve(
          jsonResponse({
            authenticated: true,
            profileComplete: true,
            user: { ...adminSession.user, roles: ["USER"] },
          }),
        );
      }
      if (path === "/api/csrf") {
        return Promise.resolve(
          jsonResponse({ parameterName: "_csrf", headerName: "X-XSRF-TOKEN", token: "csrf-value" }),
        );
      }
      return Promise.resolve(jsonResponse(jobRoles));
    });
    renderWithFetch(fetchMock);

    expect(await screen.findByRole("heading", { name: "Access denied" })).toBeInTheDocument();
    expect(fetchMock.mock.calls.some(([input]) => requestPath(input) === "/api/job-roles")).toBe(
      false,
    );
  });

  it("shows loading, empty, malformed, and failed load states safely", async () => {
    let resolveLoad: ((response: Response) => void) | undefined;
    renderJobRoles(
      new Promise((resolve) => {
        resolveLoad = resolve;
      }),
    );
    expect(
      await screen.findByRole("progressbar", { name: "Loading job roles" }),
    ).toBeInTheDocument();
    resolveLoad?.(jsonResponse([]));
    expect(await screen.findByText("No job roles found.")).toBeInTheDocument();

    vi.unstubAllGlobals();
    renderJobRoles(jsonResponse([{ id: jobRoles[0].id, title: "Engineer" }]));
    expect(
      await screen.findByText("We couldn’t load job roles. Please try again."),
    ).toBeInTheDocument();

    vi.unstubAllGlobals();
    renderJobRoles(jsonResponse({ message: "Database detail" }, 500));
    expect(
      await screen.findByText("We couldn’t load job roles. Please try again."),
    ).toBeInTheDocument();
    expect(screen.queryByText("Database detail")).toBeNull();
  });

  it("disables creation until the catalogue has loaded", async () => {
    renderJobRoles(new Promise(() => undefined));

    expect(await screen.findByRole("button", { name: "Create job role" })).toBeDisabled();
  });

  it("keeps creation disabled after the catalogue fails", async () => {
    renderJobRoles(jsonResponse({}, 500));

    await screen.findByText("We couldn’t load job roles. Please try again.");
    expect(screen.getByRole("button", { name: "Create job role" })).toBeDisabled();
  });

  it("opens a populated edit dialog", async () => {
    renderJobRoles(jsonResponse(jobRoles));
    fireEvent.click(await screen.findByRole("button", { name: "Edit Director" }));

    expect(screen.getByRole("dialog", { name: "Edit job role" })).toBeInTheDocument();
    expect(screen.getByRole("textbox", { name: "Name" })).toHaveValue("Director");
  });

  it("creates a role, sends CSRF, and adds it to the sorted table", async () => {
    const created = { id: "018f09e0-7c21-7a12-9c4e-1f41d80e1483", name: "Architect" };
    const fetchMock = vi.fn((input: RequestInfo | URL, init?: RequestInit) => {
      const path = requestPath(input);
      if (path === "/api/session") return Promise.resolve(jsonResponse(adminSession));
      if (path === "/api/csrf")
        return Promise.resolve(
          jsonResponse({ parameterName: "_csrf", headerName: "X-XSRF-TOKEN", token: "csrf-value" }),
        );
      if (path === "/api/job-roles" && requestMethod(input, init) === "POST") {
        const request = input instanceof Request ? input : new Request(input, init);
        expect(request.headers.get("X-XSRF-TOKEN")).toBe("csrf-value");
        return request.json().then((body) => {
          expect(body).toEqual({ name: "Architect" });
          return jsonResponse(created, 201);
        });
      }
      return Promise.resolve(jsonResponse(jobRoles));
    });
    renderWithFetch(fetchMock);

    const createButton = await screen.findByRole("button", { name: "Create job role" });
    await waitFor(() => expect(createButton).toBeEnabled());
    fireEvent.click(createButton);
    const submit = screen.getByRole("button", { name: "Create" });
    expect(submit).toBeDisabled();
    fireEvent.change(screen.getByRole("textbox", { name: "Name" }), { target: { value: "   " } });
    expect(submit).toBeDisabled();
    fireEvent.change(screen.getByRole("textbox", { name: "Name" }), {
      target: { value: "Architect" },
    });
    fireEvent.click(submit);

    await waitFor(() =>
      expect(screen.queryByRole("dialog", { name: "Create job role" })).toBeNull(),
    );
    const rows = screen.getAllByRole("row").slice(1);
    expect(rows.map((row) => within(row).getAllByRole("cell")[0].textContent)).toEqual([
      "Architect",
      "Director",
      "Engineer",
    ]);
  });

  it("renames a role in memory and keeps the dialog open on save failure", async () => {
    let fail = false;
    const fetchMock = vi.fn((input: RequestInfo | URL, init?: RequestInit) => {
      const path = requestPath(input);
      if (path === "/api/session") return Promise.resolve(jsonResponse(adminSession));
      if (path === "/api/csrf")
        return Promise.resolve(
          jsonResponse({ parameterName: "_csrf", headerName: "X-XSRF-TOKEN", token: "csrf-value" }),
        );
      if (path === `/api/job-roles/${jobRoles[0].id}` && requestMethod(input, init) === "PUT") {
        return Promise.resolve(
          fail
            ? jsonResponse({ message: "detail" }, 500)
            : jsonResponse({ ...jobRoles[0], name: "Principal Engineer" }),
        );
      }
      return Promise.resolve(jsonResponse(jobRoles));
    });
    renderWithFetch(fetchMock);
    fireEvent.click(await screen.findByRole("button", { name: "Edit Engineer" }));
    fireEvent.change(screen.getByRole("textbox", { name: "Name" }), {
      target: { value: "Principal Engineer" },
    });
    fireEvent.click(screen.getByRole("button", { name: "Save changes" }));
    expect(await screen.findByText("Principal Engineer")).toBeInTheDocument();
    await waitFor(() => expect(screen.queryByRole("dialog")).toBeNull());

    fireEvent.click(screen.getByRole("button", { name: "Edit Principal Engineer" }));
    fail = true;
    fireEvent.click(screen.getByRole("button", { name: "Save changes" }));
    expect(await screen.findByRole("alert")).toHaveTextContent(
      "We couldn’t save this job role. Please try again.",
    );
    expect(screen.getByRole("dialog", { name: "Edit job role" })).toBeInTheDocument();
  });

  it("cancels deletion, then confirms and removes the row", async () => {
    const fetchMock = vi.fn((input: RequestInfo | URL, init?: RequestInit) => {
      const path = requestPath(input);
      if (path === "/api/session") return Promise.resolve(jsonResponse(adminSession));
      if (path === "/api/csrf")
        return Promise.resolve(
          jsonResponse({ parameterName: "_csrf", headerName: "X-XSRF-TOKEN", token: "csrf-value" }),
        );
      if (path === `/api/job-roles/${jobRoles[1].id}` && requestMethod(input, init) === "DELETE") {
        return Promise.resolve(new Response(null, { status: 204 }));
      }
      return Promise.resolve(jsonResponse(jobRoles));
    });
    renderWithFetch(fetchMock);
    fireEvent.click(await screen.findByRole("button", { name: "Delete Director" }));
    expect(screen.getByRole("dialog", { name: "Delete job role" })).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Cancel" }));
    await waitFor(() =>
      expect(screen.queryByRole("dialog", { name: "Delete job role" })).toBeNull(),
    );

    fireEvent.click(screen.getByRole("button", { name: "Delete Director" }));
    fireEvent.click(screen.getByRole("button", { name: "Delete" }));
    await waitFor(() => expect(screen.queryByText("Director")).toBeNull());
    expect(
      fetchMock.mock.calls.some(
        ([input, init]) =>
          requestPath(input) === `/api/job-roles/${jobRoles[1].id}` &&
          requestMethod(input, init) === "DELETE",
      ),
    ).toBe(true);
  });

  it("keeps an assigned role and shows the reassignment message on JOB_ROLE_IN_USE", async () => {
    const fetchMock = vi.fn((input: RequestInfo | URL, init?: RequestInit) => {
      const path = requestPath(input);
      if (path === "/api/session") return Promise.resolve(jsonResponse(adminSession));
      if (path === "/api/csrf")
        return Promise.resolve(
          jsonResponse({ parameterName: "_csrf", headerName: "X-XSRF-TOKEN", token: "csrf-value" }),
        );
      if (path.startsWith("/api/job-roles/") && requestMethod(input, init) === "DELETE") {
        return Promise.resolve(
          jsonResponse(
            { code: "JOB_ROLE_IN_USE", status: 409, message: "In use", path: "/api/job-roles" },
            409,
          ),
        );
      }
      return Promise.resolve(jsonResponse(jobRoles));
    });
    renderWithFetch(fetchMock);
    fireEvent.click(await screen.findByRole("button", { name: "Delete Director" }));
    fireEvent.click(screen.getByRole("button", { name: "Delete" }));

    expect(await screen.findByRole("alert")).toHaveTextContent(
      "Reassign users from this job role before deleting it.",
    );
    expect(screen.getByText("Director")).toBeInTheDocument();
  });

  it("shows a safe generic delete error without removing the role", async () => {
    const fetchMock = vi.fn((input: RequestInfo | URL, init?: RequestInit) => {
      const path = requestPath(input);
      if (path === "/api/session") return Promise.resolve(jsonResponse(adminSession));
      if (path === "/api/csrf")
        return Promise.resolve(
          jsonResponse({ parameterName: "_csrf", headerName: "X-XSRF-TOKEN", token: "csrf-value" }),
        );
      if (path.startsWith("/api/job-roles/") && requestMethod(input, init) === "DELETE") {
        return Promise.resolve(jsonResponse({ message: "detail" }, 500));
      }
      return Promise.resolve(jsonResponse(jobRoles));
    });
    renderWithFetch(fetchMock);
    fireEvent.click(await screen.findByRole("button", { name: "Delete Director" }));
    fireEvent.click(screen.getByRole("button", { name: "Delete" }));

    expect(await screen.findByRole("alert")).toHaveTextContent(
      "We couldn’t delete this job role. Please try again.",
    );
    expect(screen.getByText("Director")).toBeInTheDocument();
  });
});
