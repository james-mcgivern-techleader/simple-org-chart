import { fireEvent, screen } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";

import { SessionProvider } from "../../auth/session-context";
import { renderWithTheme } from "../../test/render";
import { FirstLoginProfile } from "./first-login-profile";
import { emptyProfileDocument } from "./test-profile-document";

const session = {
  authenticated: true,
  profileComplete: false,
  user: {
    id: "018f09e0-7c21-7a12-9c4e-1f41d80e147b",
    fullName: "Ada Lovelace",
    email: "ada@example.com",
    roles: ["USER"],
  },
};

const profile = {
  ...session.user,
  positionId: null,
  managerPositionId: null,
  teamId: null,
  jobRoleId: null,
  supplierName: null,
  profile: emptyProfileDocument,
};

function json(payload: unknown, status = 200): Response {
  return new Response(JSON.stringify(payload), {
    status,
    headers: {
      "Content-Type": "application/json",
      ETag: '"profile-aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"',
    },
  });
}

function pathOf(input: RequestInfo | URL): string {
  return input instanceof Request
    ? new URL(input.url).pathname
    : new URL(input.toString(), window.location.href).pathname;
}

function renderScreen(): void {
  renderWithTheme(
    <SessionProvider>
      <FirstLoginProfile />
    </SessionProvider>,
  );
}

describe("FirstLoginProfile", () => {
  afterEach(() => {
    vi.restoreAllMocks();
    vi.unstubAllGlobals();
  });

  it("shows the focused first-sign-in copy and the existing profile fields", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn((input: RequestInfo | URL) => {
        const path = pathOf(input);
        if (path === "/api/session") return Promise.resolve(json(session));
        if (path === "/api/csrf") {
          return Promise.resolve(
            json({ parameterName: "_csrf", headerName: "X-XSRF-TOKEN", token: "csrf" }),
          );
        }
        if (path === "/api/profile") return Promise.resolve(json(profile));
        if (path === "/api/position-options") return Promise.resolve(json([]));
        if (path === "/api/teams") return Promise.resolve(json([]));
        if (path === "/api/job-roles") {
          return Promise.resolve(
            json([{ id: "0199aabb-1234-7abc-8def-0123456789ab", name: "Engineer" }]),
          );
        }
        return Promise.resolve(json({}, 404));
      }),
    );

    renderScreen();

    expect(await screen.findByText("First sign-in")).toBeInTheDocument();
    expect(
      screen.getByRole("heading", { level: 1, name: "Complete your profile" }),
    ).toBeInTheDocument();
    expect(
      screen.getByText(
        "Review your details before entering the application. Your full name and job role are required.",
      ),
    ).toBeInTheDocument();
    expect(await screen.findByRole("textbox", { name: "Full name" })).toHaveValue("Ada Lovelace");
    expect(screen.getByRole("textbox", { name: "Email" })).toHaveValue("ada@example.com");
    expect(screen.getByRole("textbox", { name: "Email" })).toHaveAttribute("readonly");
    expect(screen.getByRole("textbox", { name: "Supplier name" })).toHaveValue("");
    expect(screen.getByRole("combobox", { name: "Manager position" })).toHaveValue("");
    expect(screen.getByRole("combobox", { name: "Team" })).toHaveValue("");
    expect(screen.getByRole("combobox", { name: "Job role" })).toHaveValue("");
    expect(screen.getByRole("button", { name: "Complete profile" })).toBeDisabled();
    expect(screen.queryByRole("link", { name: "Back to home" })).toBeNull();
  });

  it("shows profile loading and a safe profile load failure", async () => {
    let failProfile = false;
    vi.stubGlobal(
      "fetch",
      vi.fn((input: RequestInfo | URL) => {
        const path = pathOf(input);
        if (path === "/api/session") return Promise.resolve(json(session));
        if (path === "/api/csrf") {
          return Promise.resolve(
            json({ parameterName: "_csrf", headerName: "X-XSRF-TOKEN", token: "csrf" }),
          );
        }
        if (path === "/api/profile") {
          return failProfile
            ? Promise.resolve(json({ detail: "private" }, 500))
            : new Promise<Response>(() => undefined);
        }
        if (path === "/api/teams" || path === "/api/job-roles" || path === "/api/position-options")
          return Promise.resolve(json([]));
        return Promise.resolve(json({}, 404));
      }),
    );

    const view = renderWithTheme(
      <SessionProvider>
        <FirstLoginProfile />
      </SessionProvider>,
    );
    expect(await screen.findByRole("progressbar", { name: "Loading profile" })).toBeInTheDocument();

    view.unmount();
    failProfile = true;
    renderScreen();
    expect(await screen.findByRole("alert")).toHaveTextContent(
      "We couldn’t load your profile. Please try again.",
    );
  });

  it("keeps the form visible for catalogue and save failures", async () => {
    const fetchMock = vi.fn((input: RequestInfo | URL) => {
      const request =
        input instanceof Request
          ? input
          : new Request(new URL(input.toString(), window.location.href));
      const path = new URL(request.url).pathname;
      if (path === "/api/session") return Promise.resolve(json(session));
      if (path === "/api/csrf") {
        return Promise.resolve(
          json({ parameterName: "_csrf", headerName: "X-XSRF-TOKEN", token: "csrf" }),
        );
      }
      if (path === "/api/profile" && request.method === "PUT")
        return Promise.resolve(json({}, 500));
      if (path === "/api/profile") return Promise.resolve(json(profile));
      if (path === "/api/teams" || path === "/api/job-roles" || path === "/api/position-options")
        return Promise.resolve(json([], 500));
      return Promise.resolve(json({}, 404));
    });
    vi.stubGlobal("fetch", fetchMock);

    const first = renderWithTheme(
      <SessionProvider>
        <FirstLoginProfile />
      </SessionProvider>,
    );

    expect(
      await screen.findByText("We couldn’t load teams. Please try again."),
    ).toBeInTheDocument();
    expect(screen.getByText("We couldn’t load job roles. Please try again.")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Complete profile" })).toBeDisabled();
    first.unmount();

    vi.stubGlobal(
      "fetch",
      vi.fn((input: RequestInfo | URL) => {
        const request =
          input instanceof Request
            ? input
            : new Request(new URL(input.toString(), window.location.href));
        const path = new URL(request.url).pathname;
        if (path === "/api/session") return Promise.resolve(json(session));
        if (path === "/api/csrf") {
          return Promise.resolve(
            json({ parameterName: "_csrf", headerName: "X-XSRF-TOKEN", token: "csrf" }),
          );
        }
        if (path === "/api/profile" && request.method === "PUT")
          return Promise.resolve(json({}, 500));
        if (path === "/api/profile") return Promise.resolve(json(profile));
        if (path === "/api/position-options") return Promise.resolve(json([]));
        if (path === "/api/teams") return Promise.resolve(json([]));
        if (path === "/api/job-roles") {
          return Promise.resolve(
            json([{ id: "0199aabb-1234-7abc-8def-0123456789ab", name: "Engineer" }]),
          );
        }
        return Promise.resolve(json({}, 404));
      }),
    );
    const second = renderWithTheme(
      <SessionProvider>
        <FirstLoginProfile />
      </SessionProvider>,
    );
    const role = await screen.findByRole("combobox", { name: "Job role" });
    fireEvent.focus(role);
    fireEvent.change(role, { target: { value: "Eng" } });
    fireEvent.click(await screen.findByRole("option", { name: "Engineer" }));
    fireEvent.click(await screen.findByRole("button", { name: "Complete profile" }));
    expect(
      await screen.findByText("We couldn’t save your profile. Please try again."),
    ).toBeInTheDocument();
    second.unmount();
  });
});
