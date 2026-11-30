import { screen, waitFor } from "@testing-library/react";
import { MemoryRouter } from "react-router";
import { afterEach, expect, it, vi } from "vitest";

import { AuthBoundary } from "../../auth/auth-boundary";
import { SessionProvider } from "../../auth/session-context";
import { renderWithTheme } from "../../test/render";
import { ProfileFieldsPage } from "./profile-fields-page";

const definition = {
  id: "018f09e0-7c21-7a12-9c4e-1f41d80e147b",
  stableKey: "fullName",
  origin: "SYSTEM",
  systemFieldShape: "SCALAR_TEXT",
  customFieldType: null,
  label: "Full name",
  helpText: null,
  displaySection: "Identity",
  displayOrder: 0,
  active: true,
  userHideable: false,
  keyLocked: true,
  typeLocked: true,
  hideabilityLocked: true,
  deletionLocked: true,
  version: 0,
  etag: '"field-018f09e0-7c21-7a12-9c4e-1f41d80e147b-0"',
  options: [],
};

function response(payload: unknown, status = 200): Response {
  return new Response(JSON.stringify(payload), {
    status,
    headers: { "Content-Type": "application/json" },
  });
}

function renderPage(roles: ("USER" | "ADMIN")[], fetchMock: ReturnType<typeof vi.fn>): void {
  vi.stubGlobal("fetch", fetchMock);
  renderWithTheme(
    <SessionProvider>
      <AuthBoundary>
        <MemoryRouter initialEntries={["/directory-fields"]}>
          <ProfileFieldsPage />
        </MemoryRouter>
      </AuthBoundary>
    </SessionProvider>,
  );
}

afterEach(() => {
  vi.restoreAllMocks();
  vi.unstubAllGlobals();
});

it("lists ordered system fields and their locks for administrators", async () => {
  renderPage(
    ["USER", "ADMIN"],
    vi.fn(async (input: RequestInfo | URL) => {
      const path = new URL(
        input instanceof Request ? input.url : input.toString(),
        window.location.href,
      ).pathname;
      if (path === "/api/session")
        return response({
          authenticated: true,
          profileComplete: true,
          user: {
            id: definition.id,
            fullName: "Admin",
            email: "admin@example.com",
            roles: ["USER", "ADMIN"],
          },
        });
      if (path === "/api/csrf")
        return response({ parameterName: "_csrf", headerName: "X-XSRF-TOKEN", token: "csrf" });
      if (path === "/api/profile-field-definitions") return response([definition]);
      return response({}, 404);
    }),
  );
  expect(await screen.findByRole("heading", { name: "Directory fields" })).toBeVisible();
  const row = await screen.findByRole("row", { name: /Full name/ });
  expect(row).toHaveTextContent("System");
  expect(row).toHaveTextContent("Always visible");
});

it("keeps custom creation available when system fields take the total above 100", async () => {
  const definitions = [
    definition,
    ...Array.from({ length: 99 }, (_, index) => ({
      ...definition,
      id: `018f09e0-7c21-7a12-8c4e-${String(100_000_000_000 + index)}`,
      stableKey: `custom${index}`,
      origin: "CUSTOM" as const,
      systemFieldShape: null,
      customFieldType: "SHORT_TEXT" as const,
      label: `Custom ${index}`,
      displayOrder: index + 1,
      userHideable: true,
      hideabilityLocked: false,
      deletionLocked: false,
    })),
  ];
  renderPage(
    ["USER", "ADMIN"],
    vi.fn(async (input: RequestInfo | URL) => {
      const path = new URL(
        input instanceof Request ? input.url : input.toString(),
        window.location.href,
      ).pathname;
      if (path === "/api/session")
        return response({
          authenticated: true,
          profileComplete: true,
          user: {
            id: definition.id,
            fullName: "Admin",
            email: "admin@example.com",
            roles: ["USER", "ADMIN"],
          },
        });
      if (path === "/api/csrf")
        return response({ parameterName: "_csrf", headerName: "X-XSRF-TOKEN", token: "csrf" });
      if (path === "/api/profile-field-definitions") return response(definitions);
      return response({}, 404);
    }),
  );
  await waitFor(() => expect(screen.getByRole("button", { name: "Create field" })).toBeEnabled());
});

it("denies ordinary users without requesting the administrator catalogue", async () => {
  const fetchMock = vi.fn(async (input: RequestInfo | URL) => {
    const path = new URL(
      input instanceof Request ? input.url : input.toString(),
      window.location.href,
    ).pathname;
    if (path === "/api/session")
      return response({
        authenticated: true,
        profileComplete: true,
        user: {
          id: definition.id,
          fullName: "Employee",
          email: "employee@example.com",
          roles: ["USER"],
        },
      });
    if (path === "/api/csrf")
      return response({ parameterName: "_csrf", headerName: "X-XSRF-TOKEN", token: "csrf" });
    return response({}, 404);
  });
  renderPage(["USER"], fetchMock);
  expect(await screen.findByRole("heading", { name: "Access denied" })).toBeVisible();
  expect(
    fetchMock.mock.calls.some(
      ([input]) =>
        new URL(input instanceof Request ? input.url : input.toString(), window.location.href)
          .pathname === "/api/profile-field-definitions",
    ),
  ).toBe(false);
});
