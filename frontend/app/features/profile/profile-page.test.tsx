import { fireEvent, screen, waitFor } from "@testing-library/react";
import { MemoryRouter } from "react-router";
import { afterEach, describe, expect, it, vi } from "vitest";

import { SessionProvider } from "../../auth/session-context";
import { renderWithTheme } from "../../test/render";
import { ProfilePage } from "./profile-page";
import { emptyProfileDocument, profileDefinitions, profileIds } from "./test-profile-document";

const ids = {
  user: "018f09e0-7c21-7a12-9c4e-1f41d80e147b",
  position: "018f09e0-7c21-7a12-9c4e-1f41d80e147c",
  manager: "018f09e0-7c21-7a12-9c4e-1f41d80e147d",
  team: "018f09e0-7c21-7a12-9c4e-1f41d80e147e",
  role: "018f09e0-7c21-7a12-9c4e-1f41d80e147f",
  managerRole: "028f09e0-7c21-7a12-9c4e-1f41d80e147f",
} as const;
const session = {
  authenticated: true,
  profileComplete: true,
  user: { id: ids.user, fullName: "Ada Lovelace", email: "ada@example.com", roles: ["USER"] },
};
const profile = {
  ...session.user,
  positionId: ids.position,
  managerPositionId: ids.manager,
  teamId: ids.team,
  jobRoleId: ids.role,
  supplierName: null,
  profile: emptyProfileDocument,
};
const positionOptions = [
  { id: ids.position, fullName: "Ada Lovelace", jobRole: "Engineer", team: "Platform" },
  { id: ids.manager, fullName: "Grace Hopper", jobRole: "Director", team: null },
  {
    id: "038f09e0-7c21-7a12-9c4e-1f41d80e147f",
    fullName: null,
    jobRole: "Director",
    team: null,
  },
];

const initialEtag = '"profile-aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"';
const secondEtag = '"profile-bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb"';
const thirdEtag = '"profile-cccccccccccccccccccccccccccccccccccccccccccccccccccccccccccccccc"';

function json(payload: unknown, status = 200, etag = initialEtag): Response {
  return new Response(JSON.stringify(payload), {
    status,
    headers: {
      "Content-Type": "application/json",
      ETag: etag,
    },
  });
}

function path(input: RequestInfo | URL): string {
  return new URL(input instanceof Request ? input.url : input.toString(), window.location.href)
    .pathname;
}

function deferred<T>(): { promise: Promise<T>; resolve: (value: T) => void } {
  let resolve!: (value: T) => void;
  const promise = new Promise<T>((nextResolve) => {
    resolve = nextResolve;
  });
  return { promise, resolve };
}

function renderPage(fetchMock: ReturnType<typeof vi.fn>) {
  vi.stubGlobal("fetch", fetchMock);
  renderWithTheme(
    <SessionProvider>
      <MemoryRouter>
        <ProfilePage />
      </MemoryRouter>
    </SessionProvider>,
  );
}

function standardFetch(
  overrides?: (
    input: RequestInfo | URL,
    init?: RequestInit,
  ) => Promise<Response | undefined> | Response | undefined,
) {
  return vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
    const overridden = await overrides?.(input, init);
    if (overridden) return overridden;
    switch (path(input)) {
      case "/api/session":
        return json(session);
      case "/api/csrf":
        return json({ parameterName: "_csrf", headerName: "X-XSRF-TOKEN", token: "csrf" });
      case "/api/profile":
        return json(profile);
      case "/api/position-options":
        return json(positionOptions);
      case "/api/teams":
        return json([{ id: ids.team, name: "Platform", colour: "#123456", teamSize: 1 }]);
      case "/api/job-roles":
        return json([
          { id: ids.role, name: "Engineer" },
          { id: ids.managerRole, name: "Director" },
        ]);
      default:
        return json({}, 404);
    }
  });
}

describe("ProfilePage position structure", () => {
  afterEach(() => {
    vi.restoreAllMocks();
    vi.unstubAllGlobals();
  });

  it("displays the resolved manager occupant and current team/job role", async () => {
    renderPage(standardFetch());
    expect(await screen.findByRole("textbox", { name: "Full name" })).toHaveValue("Ada Lovelace");
    expect(screen.getByRole("combobox", { name: "Manager position" })).toHaveValue(
      "Grace Hopper — Director — Position 0e147d",
    );
    expect(screen.getByRole("combobox", { name: "Team" })).toHaveValue("Platform");
    expect(screen.getByRole("combobox", { name: "Job role" })).toHaveValue("Engineer");
  });

  it("offers occupied managers only and submits managerPositionId", async () => {
    let savedBody: unknown;
    const fetchMock = standardFetch(async (input, init) => {
      if (
        path(input) === "/api/profile" &&
        (input instanceof Request ? input.method : init?.method) === "PUT"
      ) {
        savedBody =
          input instanceof Request ? await input.clone().json() : JSON.parse(String(init?.body));
        return json(profile);
      }
      return undefined;
    });
    renderPage(fetchMock);
    const picker = await screen.findByRole("combobox", { name: "Manager position" });
    fireEvent.mouseDown(picker);
    expect(
      screen.getByRole("option", { name: "Grace Hopper — Director — Position 0e147d" }),
    ).toBeInTheDocument();
    expect(screen.queryByRole("option", { name: /Vacant/ })).toBeNull();
    fireEvent.click(screen.getByRole("button", { name: "Save profile" }));
    await waitFor(() =>
      expect(savedBody).toEqual({
        fullName: profile.fullName,
        managerPositionId: ids.manager,
        teamId: ids.team,
        jobRoleId: ids.role,
        supplierName: null,
        profile: {
          standard: { skills: [], expertise: [], links: [] },
          customValues: [],
          hiddenDefinitionIds: [],
        },
      }),
    );
  });

  it("uses the saved profile and new ETag as the baseline for a consecutive save", async () => {
    const requests: Array<{ body: Record<string, unknown>; etag: string | null }> = [];
    const sessionRefresh = deferred<Response>();
    let sessionLoads = 0;
    const firstSavedProfile = {
      ...profile,
      profile: {
        ...emptyProfileDocument,
        standard: { ...emptyProfileDocument.standard, preferredName: "Ada" },
      },
    };
    const fetchMock = standardFetch(async (input, init) => {
      if (path(input) === "/api/session") {
        sessionLoads += 1;
        return sessionLoads === 1 ? json(session) : sessionRefresh.promise;
      }
      const requestMethod = input instanceof Request ? input.method : (init?.method ?? "GET");
      if (path(input) !== "/api/profile" || requestMethod !== "PUT") return undefined;
      const headers = input instanceof Request ? input.headers : new Headers(init?.headers);
      const body =
        input instanceof Request ? await input.clone().json() : JSON.parse(String(init?.body));
      requests.push({ body, etag: headers.get("If-Match") });
      if (requests.length === 1) return json(firstSavedProfile, 200, secondEtag);
      return json(
        {
          ...firstSavedProfile,
          profile: {
            ...firstSavedProfile.profile,
            standard: { ...firstSavedProfile.profile.standard, location: "London" },
          },
        },
        200,
        thirdEtag,
      );
    });
    renderPage(fetchMock);

    fireEvent.change(await screen.findByRole("textbox", { name: "Preferred name" }), {
      target: { value: "Ada" },
    });
    fireEvent.click(screen.getByRole("button", { name: "Save profile" }));
    await waitFor(() => expect(requests).toHaveLength(1));
    sessionRefresh.resolve(json(session));
    expect(await screen.findByRole("alert")).toHaveTextContent("Your profile has been updated.");

    fireEvent.change(screen.getByRole("textbox", { name: "Location" }), {
      target: { value: "London" },
    });
    fireEvent.click(screen.getByRole("button", { name: "Save profile" }));
    await waitFor(() => expect(requests).toHaveLength(2));

    expect(requests[0]?.etag).toBe(initialEtag);
    expect(requests[1]?.etag).toBe(secondEtag);
    expect(requests[1]?.body).toEqual(
      expect.objectContaining({
        profile: expect.objectContaining({
          standard: expect.objectContaining({ preferredName: "Ada", location: "London" }),
        }),
      }),
    );
  });

  it("fails safely when position catalogue data is malformed", async () => {
    renderPage(
      standardFetch((input) =>
        path(input) === "/api/position-options"
          ? json([{ ...positionOptions[0], id: "bad" }])
          : undefined,
      ),
    );
    expect(await screen.findByRole("alert")).toHaveTextContent("couldn’t load positions");
    expect(screen.getByRole("button", { name: "Save profile" })).toBeDisabled();
  });

  it("blocks saving when the profile's position is missing from the catalogue", async () => {
    renderPage(
      standardFetch((input) =>
        path(input) === "/api/position-options"
          ? json(positionOptions.filter((position) => position.id !== ids.position))
          : undefined,
      ),
    );
    expect(await screen.findByRole("alert")).toHaveTextContent("couldn’t resolve your position");
    expect(screen.getByRole("button", { name: "Save profile" })).toBeDisabled();
  });

  it("keeps the text draft when a separate photo upload fails", async () => {
    vi.stubGlobal(
      "URL",
      class extends URL {
        static createObjectURL = vi.fn(() => "blob:preview");
        static revokeObjectURL = vi.fn();
      },
    );
    const fetchMock = standardFetch((input) => {
      if (path(input) === "/api/profile/photo") {
        return json({ code: "INVALID_PHOTO", message: "detail", status: 400 }, 400);
      }
      return undefined;
    });
    renderPage(fetchMock);
    const fullName = await screen.findByRole("textbox", { name: "Full name" });
    fireEvent.change(fullName, { target: { value: "Unsaved Ada" } });
    fireEvent.change(screen.getByLabelText("Choose profile photo"), {
      target: { files: [new File(["photo"], "photo.png", { type: "image/png" })] },
    });
    fireEvent.click(screen.getByRole("button", { name: "Upload selected photo" }));

    expect(await screen.findByRole("alert")).toHaveTextContent(
      "We couldn’t upload your photo. Please choose a valid JPEG or PNG and try again.",
    );
    expect(fullName).toHaveValue("Unsaved Ada");
  });

  it("keeps dirty text but removes stale photo privacy after a successful photo removal", async () => {
    const withHiddenPhoto = {
      ...profile,
      profile: {
        ...emptyProfileDocument,
        definitions: profileDefinitions,
        hiddenDefinitionIds: [profileIds.photo],
        photoUrl: "/api/profile/photo",
      },
    };
    const withoutPhoto = {
      ...withHiddenPhoto,
      profile: {
        ...withHiddenPhoto.profile,
        hiddenDefinitionIds: [],
        photoUrl: null,
      },
    };
    let photoRemoved = false;
    let savedBody: { fullName?: string; profile?: { hiddenDefinitionIds?: string[] } } | undefined;
    const fetchMock = standardFetch(async (input, init) => {
      const requestMethod = input instanceof Request ? input.method : (init?.method ?? "GET");
      if (path(input) === "/api/profile/photo" && requestMethod === "DELETE") {
        photoRemoved = true;
        return new Response(null, { status: 204 });
      }
      if (path(input) === "/api/profile" && requestMethod === "GET") {
        return json(photoRemoved ? withoutPhoto : withHiddenPhoto);
      }
      if (path(input) === "/api/profile" && requestMethod === "PUT") {
        savedBody =
          input instanceof Request ? await input.clone().json() : JSON.parse(String(init?.body));
        return json({ ...withoutPhoto, fullName: savedBody?.fullName ?? withoutPhoto.fullName });
      }
      return undefined;
    });
    renderPage(fetchMock);

    const fullName = await screen.findByRole("textbox", { name: "Full name" });
    expect(
      screen.getByRole("switch", { name: "Hide Photo from employee directory" }),
    ).toBeChecked();
    fireEvent.change(fullName, { target: { value: "Unsaved Ada" } });
    fireEvent.click(screen.getByRole("button", { name: "Remove photo" }));
    await waitFor(() => expect(screen.queryByRole("button", { name: "Remove photo" })).toBeNull());

    expect(fullName).toHaveValue("Unsaved Ada");
    expect(screen.queryByRole("switch", { name: "Hide Photo from employee directory" })).toBeNull();
    fireEvent.click(screen.getByRole("button", { name: "Save profile" }));
    await waitFor(() => expect(savedBody).toBeDefined());
    expect(savedBody?.fullName).toBe("Unsaved Ada");
    expect(savedBody?.profile?.hiddenDefinitionIds).not.toContain(profileIds.photo);
  });

  it("blocks photo commands while a text save is in flight", async () => {
    const saveResponse = deferred<Response>();
    const withPhoto = {
      ...profile,
      profile: { ...emptyProfileDocument, photoUrl: "/api/profile/photo" },
    };
    let photoCommands = 0;
    const fetchMock = standardFetch((input, init) => {
      const requestMethod = input instanceof Request ? input.method : (init?.method ?? "GET");
      if (path(input) === "/api/profile" && requestMethod === "GET") return json(withPhoto);
      if (path(input) === "/api/profile" && requestMethod === "PUT") return saveResponse.promise;
      if (path(input) === "/api/profile/photo") {
        photoCommands += 1;
        return new Response(null, { status: 204 });
      }
      return undefined;
    });
    renderPage(fetchMock);

    fireEvent.click(await screen.findByRole("button", { name: "Save profile" }));
    await waitFor(() => expect(screen.getByRole("button", { name: "Saving…" })).toBeDisabled());

    expect(screen.getByLabelText("Choose profile photo")).toBeDisabled();
    const remove = screen.getByRole("button", { name: "Remove photo" });
    expect(remove).toBeDisabled();
    fireEvent.click(remove);
    expect(photoCommands).toBe(0);

    saveResponse.resolve(json(withPhoto, 200, secondEtag));
    expect(await screen.findByRole("alert")).toHaveTextContent("Your profile has been updated.");
  });

  it("blocks text edits and saves while a photo upload is in flight", async () => {
    vi.stubGlobal(
      "URL",
      class extends URL {
        static createObjectURL = vi.fn(() => "blob:preview");
        static revokeObjectURL = vi.fn();
      },
    );
    const uploadResponse = deferred<Response>();
    let textSaves = 0;
    const fetchMock = standardFetch((input, init) => {
      const requestMethod = input instanceof Request ? input.method : (init?.method ?? "GET");
      if (path(input) === "/api/profile/photo" && requestMethod === "PUT") {
        return uploadResponse.promise;
      }
      if (path(input) === "/api/profile" && requestMethod === "PUT") {
        textSaves += 1;
        return json(profile, 200, secondEtag);
      }
      return undefined;
    });
    renderPage(fetchMock);

    const fullName = await screen.findByRole("textbox", { name: "Full name" });
    fireEvent.change(screen.getByLabelText("Choose profile photo"), {
      target: { files: [new File(["photo"], "photo.png", { type: "image/png" })] },
    });
    fireEvent.click(screen.getByRole("button", { name: "Upload selected photo" }));
    expect(
      await screen.findByRole("progressbar", { name: "Updating profile photo" }),
    ).toBeVisible();

    expect(fullName).toBeDisabled();
    const save = screen.getByRole("button", { name: "Save profile" });
    expect(save).toBeDisabled();
    fireEvent.click(save);
    expect(textSaves).toBe(0);

    uploadResponse.resolve(new Response(null, { status: 204 }));
    await waitFor(() =>
      expect(screen.queryByRole("progressbar", { name: "Updating profile photo" })).toBeNull(),
    );
  });
});
