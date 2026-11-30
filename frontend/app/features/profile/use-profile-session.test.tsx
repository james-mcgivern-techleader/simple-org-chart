import { act, renderHook, waitFor } from "@testing-library/react";
import { useEffect, useState, type ReactNode } from "react";
import { afterEach, describe, expect, it, vi } from "vitest";

import { SessionProvider, useSession } from "../../auth/session-context";
import { toProfileDraft, type Profile } from "./model";
import { emptyProfileDocument } from "./test-profile-document";
import { useProfile } from "./use-profile";

const profile: Profile = {
  id: "018f09e0-7c21-7a12-9c4e-1f41d80e147b",
  fullName: "Ada Lovelace",
  email: "ada@example.com",
  positionId: null,
  managerPositionId: null,
  teamId: null,
  jobRoleId: null,
  supplierName: "External Partners Ltd",
  roles: ["USER"],
  profile: emptyProfileDocument,
};
const etag = '"profile-aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"';

function jsonResponse(payload: unknown): Response {
  const response = new Response(JSON.stringify(payload), {
    headers: { "Content-Type": "application/json", ETag: etag },
  });
  // Keep body delivery inside the controlled promise queue, independent of
  // Node's Response stream scheduling under parallel-suite load.
  vi.spyOn(response, "json").mockResolvedValue(payload);
  return response;
}

function ReadySession({ children }: { children: ReactNode }) {
  const { status } = useSession();
  return status === "ready" ? children : null;
}

describe("useProfile with SessionProvider", () => {
  afterEach(() => {
    vi.restoreAllMocks();
    vi.unstubAllGlobals();
  });

  it("keeps the PUT response across CSRF rotation and loads fresh data on a later visit", async () => {
    const savedProfile = {
      ...profile,
      jobRoleId: "018f09e0-7c21-7a12-9c4e-1f41d80e147d",
      supplierName: null,
    };
    let serverProfile = profile;
    let csrfLoads = 0;
    const updateTokens: (string | null)[] = [];
    vi.stubGlobal(
      "fetch",
      vi.fn(async (input: RequestInfo | URL) => {
        const request =
          input instanceof Request
            ? input
            : new Request(new URL(input.toString(), window.location.href));
        const path = new URL(request.url).pathname;
        if (path === "/api/session") {
          return jsonResponse({ authenticated: true, profileComplete: true, user: profile });
        }
        if (path === "/api/csrf") {
          csrfLoads += 1;
          return jsonResponse({
            parameterName: "_csrf",
            headerName: "X-XSRF-TOKEN",
            token: `csrf-${csrfLoads}`,
          });
        }
        if (path === "/api/profile" && request.method === "PUT") {
          updateTokens.push(request.headers.get("X-XSRF-TOKEN"));
          return jsonResponse(savedProfile);
        }
        if (path === "/api/profile") return jsonResponse(serverProfile);
        throw new Error(`Unexpected request: ${request.method} ${path}`);
      }),
    );

    let revisit!: () => void;
    function Wrapper({ children }: { children: ReactNode }) {
      const [visit, setVisit] = useState(0);
      useEffect(() => {
        revisit = () => setVisit((current) => current + 1);
      }, []);
      return (
        <SessionProvider>
          <ReadySession key={visit}>{children}</ReadySession>
        </SessionProvider>
      );
    }
    const { result } = renderHook(() => ({ profile: useProfile(), session: useSession() }), {
      wrapper: Wrapper,
    });
    await waitFor(() =>
      expect(result.current?.profile.state).toEqual({
        status: "loaded",
        profile,
        etag,
        saveStatus: "idle",
      }),
    );

    await act(async () => {
      expect(await result.current.profile.save(toProfileDraft(savedProfile, etag))).toEqual({
        profile: savedProfile,
        etag,
      });
    });
    expect(result.current.session.csrf?.token).toBe("csrf-2");
    expect(result.current.profile.state).toEqual({
      status: "loaded",
      profile: savedProfile,
      etag,
      saveStatus: "saved",
    });

    await act(async () => {
      expect(await result.current.profile.save(toProfileDraft(savedProfile, etag))).toEqual({
        profile: savedProfile,
        etag,
      });
    });
    expect(updateTokens).toEqual(["csrf-1", "csrf-2"]);
    expect(result.current.profile.state).toEqual({
      status: "loaded",
      profile: savedProfile,
      etag,
      saveStatus: "saved",
    });

    serverProfile = { ...profile, supplierName: "Updated supplier" };
    act(() => revisit());
    await waitFor(() =>
      expect(result.current.profile.state).toEqual({
        status: "loaded",
        profile: serverProfile,
        etag,
        saveStatus: "idle",
      }),
    );
  });
});
