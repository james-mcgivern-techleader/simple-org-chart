import { fireEvent, screen, waitFor } from "@testing-library/react";
import { useState } from "react";
import { describe, expect, it, vi } from "vitest";

import type { OwnerProfileResponse } from "../../api/generated/types.gen";
import { renderWithTheme } from "../../test/render";
import type { ProfileSaveStatus } from "./use-profile";
import { ProfileForm } from "./profile-form";
import {
  emptyProfileDocument,
  populatedProfileDocument,
  profileDefinitions,
  profileIds,
} from "./test-profile-document";

const etag = '"profile-aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"';
const latestEtag = '"profile-bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb"';
const profile: OwnerProfileResponse = {
  id: "018f09e0-7c21-7a12-9c4e-1f41d80e147d",
  fullName: "Ada Lovelace",
  email: "ada@example.com",
  positionId: null,
  managerPositionId: null,
  teamId: null,
  jobRoleId: "018f09e0-7c21-7a12-9c4e-1f41d80e147e",
  supplierName: null,
  roles: ["USER"],
  profile: populatedProfileDocument,
};
const catalogues = {
  jobRolesState: {
    status: "loaded" as const,
    jobRoles: [{ id: profile.jobRoleId!, name: "Engineer" }],
  },
  teamsState: { status: "loaded" as const, teams: [] },
  positionsState: { status: "loaded" as const, positions: [] },
};

describe("ProfileForm directory privacy", () => {
  it("explains visible-by-default directory scope and separate administrator/integration access", () => {
    renderWithTheme(
      <ProfileForm
        {...catalogues}
        etag={etag}
        profile={profile}
        reload={vi.fn().mockResolvedValue(true)}
        save={vi.fn().mockResolvedValue(true)}
        saveStatus="idle"
      />,
    );
    expect(
      screen.getByText(
        "Profile values are visible in the employee directory by default. Hiding a value only removes it from the employee directory. Administrators can still see it in People, and installation integrations use separate access rules.",
      ),
    ).toBeInTheDocument();
    expect(
      screen.getByRole("switch", { name: "Hide Short text from employee directory" }),
    ).toBeChecked();
    expect(screen.getByLabelText("Full name: Always visible")).toHaveTextContent("Always visible");
  });

  it("shows specific always-visible notices for populated locked structural fields", () => {
    const positionId = "018f09e0-7c21-7a12-9c4e-1f41d80e1480";
    const managerPositionId = "018f09e0-7c21-7a12-9c4e-1f41d80e1481";
    const teamId = "018f09e0-7c21-7a12-9c4e-1f41d80e1482";
    renderWithTheme(
      <ProfileForm
        etag={etag}
        jobRolesState={catalogues.jobRolesState}
        positionsState={{
          status: "loaded",
          positions: [
            { id: positionId, fullName: "Ada Lovelace", jobRole: "Engineer", team: "Platform" },
            {
              id: managerPositionId,
              fullName: "Grace Hopper",
              jobRole: "Director",
              team: "Platform",
            },
          ],
        }}
        profile={{ ...profile, positionId, managerPositionId, teamId }}
        reload={vi.fn().mockResolvedValue(true)}
        save={vi.fn().mockResolvedValue(true)}
        saveStatus="idle"
        teamsState={{
          status: "loaded",
          teams: [{ id: teamId, name: "Platform", colour: "#123456", teamSize: 2 }],
        }}
      />,
    );

    expect(screen.getByLabelText("Job role: Always visible")).toHaveTextContent("Always visible");
    expect(screen.getByLabelText("Team: Always visible")).toHaveTextContent("Always visible");
    expect(screen.getByLabelText("Manager chain: Always visible")).toHaveTextContent(
      "Always visible",
    );
  });

  it("does not show link privacy for a newly added entirely blank link", () => {
    renderWithTheme(
      <ProfileForm
        {...catalogues}
        etag={etag}
        profile={{
          ...profile,
          profile: { ...profile.profile, standard: { ...profile.profile.standard, links: [] } },
        }}
        reload={vi.fn().mockResolvedValue(true)}
        save={vi.fn().mockResolvedValue(true)}
        saveStatus="idle"
      />,
    );

    expect(screen.queryByRole("switch", { name: "Hide Links from employee directory" })).toBeNull();
    fireEvent.click(screen.getByRole("button", { name: "Add link" }));
    expect(screen.queryByRole("switch", { name: "Hide Links from employee directory" })).toBeNull();
  });

  it("adds values visibly by default and removes illegal privacy controls when cleared", () => {
    const emptyCustom = {
      ...profile,
      profile: {
        ...emptyProfileDocument,
        definitions: profileDefinitions,
        hiddenDefinitionIds: [],
      },
    };
    renderWithTheme(
      <ProfileForm
        {...catalogues}
        etag={etag}
        profile={emptyCustom}
        reload={vi.fn().mockResolvedValue(true)}
        save={vi.fn().mockResolvedValue(true)}
        saveStatus="idle"
      />,
    );
    expect(
      screen.queryByRole("switch", { name: "Hide Short text from employee directory" }),
    ).toBeNull();
    fireEvent.change(screen.getByRole("textbox", { name: "Short text" }), {
      target: { value: "New value" },
    });
    const privacy = screen.getByRole("switch", {
      name: "Hide Short text from employee directory",
    });
    expect(privacy).not.toBeChecked();
    fireEvent.click(privacy);
    fireEvent.change(screen.getByRole("textbox", { name: "Short text" }), {
      target: { value: "" },
    });
    expect(
      screen.queryByRole("switch", { name: "Hide Short text from employee directory" }),
    ).toBeNull();
  });

  it("removes a standard field's hidden override when its value is cleared", async () => {
    const locationId = profileIds.location;
    const save = vi.fn().mockResolvedValue(true);
    const profileWithHiddenLocation = {
      ...profile,
      profile: {
        ...profile.profile,
        standard: { ...profile.profile.standard, location: "London" },
        hiddenDefinitionIds: [...profile.profile.hiddenDefinitionIds, locationId],
      },
    };
    renderWithTheme(
      <ProfileForm
        {...catalogues}
        etag={etag}
        profile={profileWithHiddenLocation}
        reload={vi.fn().mockResolvedValue(true)}
        save={save}
        saveStatus="idle"
      />,
    );

    expect(
      screen.getByRole("switch", { name: "Hide Location from employee directory" }),
    ).toBeChecked();
    fireEvent.change(screen.getByRole("textbox", { name: "Location" }), {
      target: { value: "" },
    });
    expect(
      screen.queryByRole("switch", { name: "Hide Location from employee directory" }),
    ).toBeNull();
    fireEvent.click(screen.getByRole("button", { name: "Save profile" }));

    await waitFor(() => expect(save).toHaveBeenCalledOnce());
    expect(save.mock.calls[0]?.[0].profile.hiddenDefinitionIds).not.toContain(locationId);
  });

  it("submits all structural, standard, custom, and legal privacy values atomically", async () => {
    const save = vi.fn().mockResolvedValue(true);
    renderWithTheme(
      <ProfileForm
        {...catalogues}
        etag={etag}
        profile={profile}
        reload={vi.fn().mockResolvedValue(true)}
        save={save}
        saveStatus="idle"
      />,
    );
    fireEvent.change(screen.getByRole("textbox", { name: "Preferred name" }), {
      target: { value: "Augusta" },
    });
    fireEvent.change(screen.getByRole("textbox", { name: "Decimal" }), {
      target: { value: "001.2300" },
    });
    fireEvent.click(screen.getByRole("button", { name: "Save profile" }));
    await waitFor(() => expect(save).toHaveBeenCalledOnce());
    expect(save).toHaveBeenCalledWith(
      expect.objectContaining({
        etag,
        profile: expect.objectContaining({
          standard: expect.objectContaining({ preferredName: "Augusta" }),
          customValues: expect.arrayContaining([
            { definitionId: profileIds.decimal, type: "DECIMAL", value: "001.2300" },
          ]),
          hiddenDefinitionIds: [profileIds.shortText],
        }),
      }),
    );
  });

  it("discards a stale draft before adopting the latest profile and ETag", async () => {
    const save = vi.fn().mockResolvedValue(false);
    function Harness() {
      const [status, setStatus] = useState<ProfileSaveStatus>("idle");
      const [currentProfile, setCurrentProfile] = useState(profile);
      const [currentEtag, setCurrentEtag] = useState(etag);
      return (
        <ProfileForm
          {...catalogues}
          etag={currentEtag}
          profile={currentProfile}
          reload={async () => {
            setCurrentProfile({ ...profile, fullName: "Latest Ada" });
            setCurrentEtag(latestEtag);
            setStatus("idle");
            return true;
          }}
          save={async (draft) => {
            await save(draft);
            const stale = save.mock.calls.length === 1;
            setStatus(stale ? "stale" : "saved");
            return !stale;
          }}
          saveStatus={status}
        />
      );
    }
    renderWithTheme(<Harness />);
    fireEvent.change(screen.getByRole("textbox", { name: "Full name" }), {
      target: { value: "Unsaved Ada" },
    });
    fireEvent.click(screen.getByRole("button", { name: "Save profile" }));
    expect(await screen.findByRole("alert")).toHaveTextContent(
      "This profile changed elsewhere. To continue, discard your draft and load the latest profile.",
    );
    expect(screen.getByRole("textbox", { name: "Full name" })).toHaveValue("Unsaved Ada");
    expect(save).toHaveBeenCalledOnce();
    expect(screen.getByRole("button", { name: "Save profile" })).toBeDisabled();

    fireEvent.change(screen.getByRole("textbox", { name: "Full name" }), {
      target: { value: "Still unsaved Ada" },
    });
    expect(screen.getByRole("textbox", { name: "Full name" })).toHaveValue("Still unsaved Ada");
    expect(screen.getByRole("button", { name: "Discard draft and reload" })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Save profile" })).toBeDisabled();

    fireEvent.click(screen.getByRole("button", { name: "Discard draft and reload" }));
    await waitFor(() =>
      expect(screen.getByRole("textbox", { name: "Full name" })).toHaveValue("Latest Ada"),
    );
    expect(save).toHaveBeenCalledOnce();
    fireEvent.click(screen.getByRole("button", { name: "Save profile" }));
    await waitFor(() => expect(save).toHaveBeenCalledTimes(2));
    expect(save.mock.calls[1]?.[0]).toEqual(
      expect.objectContaining({ etag: latestEtag, fullName: "Latest Ada" }),
    );
  });
});
