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
  email: "058f09e0-7c21-7a12-9c4e-1f41d80e147b",
  supplier: "068f09e0-7c21-7a12-9c4e-1f41d80e147b",
  skills: "078f09e0-7c21-7a12-9c4e-1f41d80e147b",
  expertise: "088f09e0-7c21-7a12-9c4e-1f41d80e147b",
  links: "098f09e0-7c21-7a12-9c4e-1f41d80e147b",
  photo: "0a8f09e0-7c21-7a12-9c4e-1f41d80e147b",
  single: "0b8f09e0-7c21-7a12-9c4e-1f41d80e147b",
  singleActive: "0c8f09e0-7c21-7a12-9c4e-1f41d80e147b",
  singleInactive: "0d8f09e0-7c21-7a12-9c4e-1f41d80e147b",
  multi: "0e8f09e0-7c21-7a12-9c4e-1f41d80e147b",
  multiActive: "0f8f09e0-7c21-7a12-9c4e-1f41d80e147b",
  multiInactive: "108f09e0-7c21-7a12-9c4e-1f41d80e147b",
} as const;
const profile: AdminPersonProfileResponse = {
  id: ids.person,
  fullName: "Ada Lovelace",
  email: "ada@example.com",
  supplierName: "Analytical Engines Ltd",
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
      skills: ["Mathematics", "Programming"],
      expertise: ["Algorithms"],
      links: [
        {
          id: "118f09e0-7c21-7a12-9c4e-1f41d80e147b",
          type: "LINKEDIN",
          label: "LinkedIn profile",
          url: "https://www.linkedin.com/in/ada",
        },
      ],
    },
    customValues: [
      { definitionId: ids.active, type: "SHORT_TEXT", value: "Private active value" },
      { definitionId: ids.archived, type: "SHORT_TEXT", value: "Archived value" },
      { definitionId: ids.single, type: "SINGLE_SELECT", optionId: ids.singleInactive },
      {
        definitionId: ids.multi,
        type: "MULTI_SELECT",
        optionIds: [ids.multiActive, ids.multiInactive],
      },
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
      ...[
        [ids.email, "email", "Email", "SCALAR_TEXT"],
        [ids.supplier, "supplierName", "Supplier name", "SCALAR_TEXT"],
        [ids.skills, "skills", "Skills", "TAG_LIST"],
        [ids.expertise, "expertise", "Areas of expertise", "TAG_LIST"],
        [ids.links, "links", "Links", "LINK_LIST"],
        [ids.photo, "photo", "Photo", "PHOTO"],
      ].map(([id, stableKey, label, systemFieldShape], index) => ({
        id,
        stableKey,
        label,
        helpText: null,
        displaySection: "Directory",
        displayOrder: index + 3,
        origin: "SYSTEM" as const,
        systemFieldShape: systemFieldShape as "SCALAR_TEXT" | "TAG_LIST" | "LINK_LIST" | "PHOTO",
        customFieldType: null,
        active: true,
        userHideable: true,
        hiddenFromDirectory: true,
        version: 0,
        options: [],
      })),
      {
        id: ids.single,
        stableKey: "officeChoice",
        label: "Office choice",
        helpText: null,
        displaySection: "Custom",
        displayOrder: 9,
        origin: "CUSTOM",
        systemFieldShape: null,
        customFieldType: "SINGLE_SELECT",
        active: true,
        userHideable: true,
        hiddenFromDirectory: false,
        version: 1,
        options: [
          { id: ids.singleActive, label: "London", displayOrder: 0, active: true, version: 0 },
          {
            id: ids.singleInactive,
            label: "Retired office",
            displayOrder: 1,
            active: false,
            version: 1,
          },
        ],
      },
      {
        id: ids.multi,
        stableKey: "projectSkills",
        label: "Project skills",
        helpText: null,
        displaySection: "Custom",
        displayOrder: 10,
        origin: "CUSTOM",
        systemFieldShape: null,
        customFieldType: "MULTI_SELECT",
        active: true,
        userHideable: true,
        hiddenFromDirectory: false,
        version: 1,
        options: [
          {
            id: ids.multiActive,
            label: "Modern stack",
            displayOrder: 0,
            active: true,
            version: 0,
          },
          {
            id: ids.multiInactive,
            label: "Legacy stack",
            displayOrder: 1,
            active: false,
            version: 1,
          },
        ],
      },
    ],
    hiddenDefinitionIds: [
      ids.location,
      ids.active,
      ids.email,
      ids.supplier,
      ids.skills,
      ids.expertise,
      ids.links,
      ids.photo,
    ],
    version: 4,
    photoUrl: "/api/directory/people/photo/ada",
  },
};

function json(payload: unknown, status = 200, etag = '"profile-2-0-4"'): ApiRequestResult {
  return {
    kind: "success",
    response: new Response(JSON.stringify(payload), { status, headers: { ETag: etag } }),
  };
}

function deferred<T>(): { promise: Promise<T>; resolve: (value: T) => void } {
  let resolve!: (value: T) => void;
  const promise = new Promise<T>((nextResolve) => {
    resolve = nextResolve;
  });
  return { promise, resolve };
}

function typeCharacterByCharacter(input: HTMLElement, value: string): void {
  let next = "";
  for (const character of value) {
    next += character;
    fireEvent.change(input, { target: { value: next } });
  }
}

it("shows hidden and archived values in People and submits explicit archive removal", async () => {
  const request = vi.fn<ApiRequest>(async (_input, init) => {
    if (init?.method === "PUT") return json(profile, 200, '"profile-3-0-5"');
    return json(profile);
  });
  renderWithTheme(<AdminPersonProfile personId={ids.person} request={request} />);
  expect(await screen.findByRole("heading", { name: "Directory profile" })).toBeVisible();
  expect(screen.getAllByText("Hidden from Directory")).toHaveLength(8);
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
  expect(body.profile.hiddenDefinitionIds).toEqual(profile.profile.hiddenDefinitionIds);
  expect(body.profile.customValues).toEqual([
    { definitionId: ids.active, type: "SHORT_TEXT", value: "Private active value" },
    { definitionId: ids.multi, type: "MULTI_SELECT", optionIds: [ids.multiActive] },
  ]);
  expect(body.archivedRemovals).toEqual([{ definitionId: ids.archived }]);
});

it("renders every populated system value with its administrator-only hidden state", async () => {
  const request = vi.fn<ApiRequest>(async () => json(profile));
  renderWithTheme(<AdminPersonProfile personId={ids.person} request={request} />);
  await screen.findByRole("heading", { name: "Directory profile" });

  for (const [groupName, value] of [
    ["Email directory value", "ada@example.com"],
    ["Supplier name directory value", "Analytical Engines Ltd"],
  ]) {
    const group = screen.getByRole("group", { name: groupName });
    expect(group).toHaveTextContent(value);
    expect(within(group).getByText("Hidden from Directory")).toBeVisible();
  }
  const skills = screen.getByRole("group", { name: "Skills directory value" });
  expect(within(skills).getByRole("textbox", { name: "Skills" })).toHaveValue(
    "Mathematics, Programming",
  );
  expect(within(skills).getByText("Hidden from Directory")).toBeVisible();
  const expertise = screen.getByRole("group", { name: "Areas of expertise directory value" });
  expect(within(expertise).getByRole("textbox", { name: "Areas of expertise" })).toHaveValue(
    "Algorithms",
  );
  expect(within(expertise).getByText("Hidden from Directory")).toBeVisible();
  const links = screen.getByRole("group", { name: "Links directory value" });
  expect(within(links).getByDisplayValue("LinkedIn profile")).toBeVisible();
  expect(within(links).getByDisplayValue("https://www.linkedin.com/in/ada")).toBeVisible();
  expect(within(links).getByText("Hidden from Directory")).toBeVisible();
  const photo = screen.getByRole("group", { name: "Photo directory value" });
  expect(within(photo).getByRole("img", { name: "Ada Lovelace profile photo" })).toBeVisible();
  expect(within(photo).getByText("Hidden from Directory")).toBeVisible();
});

it("removes hidden IDs when standard and custom values are cleared", async () => {
  const request = vi.fn<ApiRequest>(async (_input, init) => {
    if (init?.method === "PUT") return json(profile, 200, '"profile-3-0-5"');
    return json(profile);
  });
  renderWithTheme(<AdminPersonProfile personId={ids.person} request={request} />);
  fireEvent.change(await screen.findByRole("textbox", { name: "Location" }), {
    target: { value: "" },
  });
  fireEvent.change(screen.getByRole("textbox", { name: "Skills" }), {
    target: { value: "" },
  });
  fireEvent.change(screen.getByRole("textbox", { name: "Private note" }), {
    target: { value: "" },
  });
  fireEvent.click(screen.getByRole("button", { name: "Save directory profile" }));
  await waitFor(() => expect(request).toHaveBeenCalledTimes(2));
  const body = JSON.parse(String(request.mock.calls[1]?.[1]?.body));
  expect(body.profile.standard.location).toBeUndefined();
  expect(body.profile.standard.skills).toEqual([]);
  expect(body.profile.customValues).not.toEqual(
    expect.arrayContaining([expect.objectContaining({ definitionId: ids.active })]),
  );
  expect(body.profile.hiddenDefinitionIds).not.toEqual(
    expect.arrayContaining([ids.location, ids.skills, ids.active]),
  );
  expect(body.profile.hiddenDefinitionIds).toEqual(
    expect.arrayContaining([ids.email, ids.supplier, ids.expertise, ids.links, ids.photo]),
  );
});

it("submits ordered skills and expertise typed character-by-character", async () => {
  const request = vi.fn<ApiRequest>(async (_input, init) => {
    if (init?.method === "PUT") return json(profile, 200, '"profile-3-0-5"');
    return json(profile);
  });
  renderWithTheme(<AdminPersonProfile personId={ids.person} request={request} />);

  typeCharacterByCharacter(
    await screen.findByRole("textbox", { name: "Skills" }),
    "Java, PostgreSQL",
  );
  typeCharacterByCharacter(
    screen.getByRole("textbox", { name: "Areas of expertise" }),
    "Architecture, Delivery",
  );
  fireEvent.click(screen.getByRole("button", { name: "Save directory profile" }));
  await waitFor(() => expect(request).toHaveBeenCalledTimes(2));

  const body = JSON.parse(String(request.mock.calls[1]?.[1]?.body));
  expect(body.profile.standard.skills).toEqual(["Java", "PostgreSQL"]);
  expect(body.profile.standard.expertise).toEqual(["Architecture", "Delivery"]);
});

it("keeps inactive selections in archived history and out of active editors and requests", async () => {
  const request = vi.fn<ApiRequest>(async (_input, init) => {
    if (init?.method === "PUT") return json(profile, 200, '"profile-3-0-5"');
    return json(profile);
  });
  renderWithTheme(<AdminPersonProfile personId={ids.person} request={request} />);
  const office = await screen.findByRole("combobox", { name: "Office choice" });
  fireEvent.mouseDown(office);
  expect(await screen.findByRole("option", { name: "London" })).toBeVisible();
  expect(screen.queryByRole("option", { name: "Retired office" })).toBeNull();
  fireEvent.click(screen.getByRole("option", { name: "Not set" }));

  const projectSkills = screen.getByRole("listbox", { name: "Project skills" });
  expect(within(projectSkills).getByRole("option", { name: "Modern stack" })).toBeVisible();
  expect(within(projectSkills).queryByRole("option", { name: "Legacy stack" })).toBeNull();
  const archived = screen.getByRole("group", { name: "Archived profile values" });
  expect(archived).toHaveTextContent("Retired office");
  expect(archived).toHaveTextContent("Legacy stack");
  fireEvent.click(within(archived).getByRole("checkbox", { name: "Remove Office choice" }));
  fireEvent.click(within(archived).getByRole("checkbox", { name: "Remove Project skills" }));
  fireEvent.click(screen.getByRole("button", { name: "Save directory profile" }));
  await waitFor(() => expect(request).toHaveBeenCalledTimes(2));
  const body = JSON.parse(String(request.mock.calls[1]?.[1]?.body));
  expect(body.profile.customValues).toEqual([
    { definitionId: ids.active, type: "SHORT_TEXT", value: "Private active value" },
    { definitionId: ids.multi, type: "MULTI_SELECT", optionIds: [ids.multiActive] },
  ]);
  expect(body.archivedRemovals).toEqual(
    expect.arrayContaining([
      { definitionId: ids.single, optionIds: [ids.singleInactive] },
      { definitionId: ids.multi, optionIds: [ids.multiInactive] },
    ]),
  );
});

it("reconciles hidden photo state after removal without discarding the profile draft", async () => {
  const withoutPhoto: AdminPersonProfileResponse = {
    ...profile,
    profile: {
      ...profile.profile,
      photoUrl: null,
      hiddenDefinitionIds: profile.profile.hiddenDefinitionIds.filter((id) => id !== ids.photo),
      definitions: profile.profile.definitions.map((definition) =>
        definition.id === ids.photo ? { ...definition, hiddenFromDirectory: false } : definition,
      ),
    },
  };
  let photoRemoved = false;
  const request = vi.fn<ApiRequest>(async (_input, init) => {
    if (init?.method === "DELETE") {
      photoRemoved = true;
      return { kind: "success", response: new Response(null, { status: 204 }) };
    }
    if (init?.method === "PUT") return json(withoutPhoto, 200, '"profile-3-0-5"');
    return json(photoRemoved ? withoutPhoto : profile);
  });
  renderWithTheme(<AdminPersonProfile personId={ids.person} request={request} />);
  fireEvent.change(await screen.findByRole("textbox", { name: "Location" }), {
    target: { value: "Paris" },
  });
  fireEvent.click(screen.getByRole("button", { name: "Remove photo" }));
  await waitFor(() => expect(request).toHaveBeenCalledTimes(3));
  fireEvent.click(screen.getByRole("button", { name: "Save directory profile" }));
  await waitFor(() => expect(request).toHaveBeenCalledTimes(4));
  const body = JSON.parse(String(request.mock.calls[3]?.[1]?.body));
  expect(body.profile.standard.location).toBe("Paris");
  expect(body.profile.hiddenDefinitionIds).not.toContain(ids.photo);
  expect(body.profile.hiddenDefinitionIds).toContain(ids.email);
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

it("locks every administrator profile mutation while a save is in flight", async () => {
  const saveResponse = deferred<ApiRequestResult>();
  const request = vi.fn<ApiRequest>(async (_input, init) => {
    if (init?.method === "PUT") return saveResponse.promise;
    if (init?.method === "DELETE" || init?.body instanceof FormData) {
      return { kind: "success", response: new Response(null, { status: 204 }) };
    }
    return json(profile);
  });
  renderWithTheme(<AdminPersonProfile personId={ids.person} request={request} />);

  const location = await screen.findByRole("textbox", { name: "Location" });
  const archivedRemoval = within(
    screen.getByRole("group", { name: "Archived profile values" }),
  ).getByRole("checkbox", { name: "Remove Legacy note" });
  fireEvent.click(screen.getByRole("button", { name: "Save directory profile" }));
  await waitFor(() => expect(request).toHaveBeenCalledTimes(2));

  expect(location).toBeDisabled();
  expect(archivedRemoval).toBeDisabled();
  expect(screen.getByLabelText("Choose profile photo")).toBeDisabled();
  const removePhoto = screen.getByRole("button", { name: "Remove photo" });
  expect(removePhoto).toBeDisabled();
  fireEvent.change(location, { target: { value: "Lost Paris" } });
  fireEvent.click(archivedRemoval);
  fireEvent.click(removePhoto);
  expect(request).toHaveBeenCalledTimes(2);

  saveResponse.resolve(json(profile, 200, '"profile-3-0-5"'));
  await waitFor(() =>
    expect(screen.getByRole("button", { name: "Save directory profile" })).toBeEnabled(),
  );
  expect(screen.getByRole("textbox", { name: "Location" })).toHaveValue("Hidden London");
  expect(archivedRemoval).not.toBeChecked();
});
