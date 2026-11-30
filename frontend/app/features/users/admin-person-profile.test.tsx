import { fireEvent, screen, waitFor, within } from "@testing-library/react";
import { expect, it, vi } from "vitest";

import type { AdminPersonProfileResponse } from "../../api/generated/types.gen";
import type { ApiRequest, ApiRequestResult } from "../../auth/session";
import { renderWithTheme } from "../../test/render";
import { AdminPersonProfile } from "./admin-person-profile";

const ids = {
  person: "018f09e0-7c21-7a12-9c4e-1f41d80e147b",
  location: "028f09e0-7c21-7a12-9c4e-1f41d80e147b",
  active: "038f09e0-7c21-7a12-9c4e-1f41d80e147b",
  archived: "048f09e0-7c21-7a12-9c4e-1f41d80e147b",
} as const;
const profile: AdminPersonProfileResponse = {
  id: ids.person,
  fullName: "Ada Lovelace",
  email: "ada@example.com",
  supplierName: null,
  positionId: null,
  managerPositionId: null,
  teamId: null,
  jobRoleId: null,
  userVersion: 2,
  positionVersion: null,
  profile: {
    standard: {
      preferredName: null,
      pronouns: null,
      location: "Hidden London",
      timeZone: null,
      phone: null,
      workingPattern: null,
      responsibilities: null,
      skills: [],
      expertise: [],
      links: [],
    },
    customValues: [
      { definitionId: ids.active, type: "SHORT_TEXT", value: "Private active value" },
      { definitionId: ids.archived, type: "SHORT_TEXT", value: "Archived value" },
    ],
    definitions: [
      {
        id: ids.location,
        stableKey: "location",
        label: "Location",
        helpText: null,
        displaySection: "Contact",
        displayOrder: 0,
        origin: "SYSTEM",
        systemFieldShape: "SCALAR_TEXT",
        customFieldType: null,
        active: true,
        userHideable: true,
        hiddenFromDirectory: true,
        version: 0,
        options: [],
      },
      {
        id: ids.active,
        stableKey: "privateNote",
        label: "Private note",
        helpText: null,
        displaySection: "Custom",
        displayOrder: 1,
        origin: "CUSTOM",
        systemFieldShape: null,
        customFieldType: "SHORT_TEXT",
        active: true,
        userHideable: true,
        hiddenFromDirectory: true,
        version: 1,
        options: [],
      },
      {
        id: ids.archived,
        stableKey: "legacyNote",
        label: "Legacy note",
        helpText: null,
        displaySection: "Custom",
        displayOrder: 2,
        origin: "CUSTOM",
        systemFieldShape: null,
        customFieldType: "SHORT_TEXT",
        active: false,
        userHideable: true,
        hiddenFromDirectory: false,
        version: 3,
        options: [],
      },
    ],
    hiddenDefinitionIds: [ids.location, ids.active],
    version: 4,
    photoUrl: null,
  },
};

function json(payload: unknown, status = 200, etag = '"profile-2-0-4"'): ApiRequestResult {
  return {
    kind: "success",
    response: new Response(JSON.stringify(payload), { status, headers: { ETag: etag } }),
  };
}

it("shows hidden and archived values in People and submits explicit archive removal", async () => {
  const request = vi.fn<ApiRequest>(async (_input, init) => {
    if (init?.method === "PUT") return json(profile, 200, '"profile-3-0-5"');
    return json(profile);
  });
  renderWithTheme(<AdminPersonProfile personId={ids.person} request={request} />);
  expect(await screen.findByRole("heading", { name: "Directory profile" })).toBeVisible();
  expect(screen.getAllByText("Hidden from Directory")).toHaveLength(2);
  const archived = screen.getByRole("group", { name: "Archived profile values" });
  expect(archived).toHaveTextContent("Legacy note");
  expect(archived).toHaveTextContent("Archived value");
  fireEvent.click(within(archived).getByRole("checkbox", { name: "Remove Legacy note" }));
  fireEvent.change(screen.getByRole("textbox", { name: "Location" }), {
    target: { value: "Paris" },
  });
  fireEvent.click(screen.getByRole("button", { name: "Save directory profile" }));
  await waitFor(() => expect(request).toHaveBeenCalledTimes(2));
  const [, save] = request.mock.calls;
  const body = JSON.parse(String(save?.[1]?.body));
  expect(body.profile.standard.location).toBe("Paris");
  expect(body.profile.hiddenDefinitionIds).toEqual([ids.location, ids.active]);
  expect(body.profile.customValues).toEqual([
    { definitionId: ids.active, type: "SHORT_TEXT", value: "Private active value" },
  ]);
  expect(body.archivedRemovals).toEqual([{ definitionId: ids.archived }]);
});

it("preserves the complete administrator draft when its validator is stale", async () => {
  const request = vi
    .fn<ApiRequest>()
    .mockResolvedValueOnce(json(profile))
    .mockResolvedValueOnce(json({ code: "PROFILE_STALE" }, 412));
  renderWithTheme(<AdminPersonProfile personId={ids.person} request={request} />);
  fireEvent.change(await screen.findByRole("textbox", { name: "Location" }), {
    target: { value: "Paris" },
  });
  fireEvent.click(screen.getByRole("button", { name: "Save directory profile" }));
  expect(await screen.findByRole("alert")).toHaveTextContent("changed by someone else");
  expect(screen.getByRole("textbox", { name: "Location" })).toHaveValue("Paris");
});
