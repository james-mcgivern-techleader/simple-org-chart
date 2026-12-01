import { fireEvent, screen, waitFor } from "@testing-library/react";
import { useState } from "react";
import { describe, expect, it, vi } from "vitest";

import { REPORTING_CYCLE_MESSAGE } from "../../reporting-cycle";
import { renderWithTheme } from "../../test/render";
import { ProfileForm } from "./profile-form";
import type { Profile, ProfileDraft } from "./model";
import type { ProfileSaveStatus } from "./use-profile";
import { emptyProfileDocument } from "./test-profile-document";

function typeCharacterByCharacter(input: HTMLElement, value: string): void {
  let next = "";
  for (const character of value) {
    next += character;
    fireEvent.change(input, { target: { value: next } });
  }
}

const profile: Profile = {
  id: "018f09e0-7c21-7a12-9c4e-1f41d80e147d",
  fullName: "Setup Admin",
  email: "admin@example.com",
  positionId: null,
  managerPositionId: null,
  teamId: null,
  jobRoleId: null,
  supplierName: null,
  roles: ["USER", "ADMIN"],
  profile: emptyProfileDocument,
};

const catalogueProps = {
  jobRolesState: {
    status: "loaded" as const,
    jobRoles: [{ id: "018f09e0-7c21-7a12-9c4e-1f41d80e147e", name: "Engineer" }],
  },
  teamsState: {
    status: "loaded" as const,
    teams: [
      {
        id: "018f09e0-7c21-7a12-9c4e-1f41d80e147f",
        name: "Platform",
        colour: "#123456",
        teamSize: 0,
      },
    ],
  },
  positionsState: { status: "loaded" as const, positions: [] },
  etag: '"profile-aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"',
  reload: vi.fn().mockResolvedValue(true),
};

describe("ProfileForm", () => {
  it("requires a resolved role before submitting a provisioned profile", async () => {
    const save = vi.fn().mockResolvedValue(true);
    renderWithTheme(
      <ProfileForm {...catalogueProps} profile={profile} save={save} saveStatus="idle" />,
    );

    expect(screen.getByRole("button", { name: "Save profile" })).toBeDisabled();
    const role = screen.getByRole("combobox", { name: "Job role" });
    fireEvent.focus(role);
    fireEvent.change(role, { target: { value: "Eng" } });
    fireEvent.click(await screen.findByRole("option", { name: "Engineer" }));
    expect(screen.getByRole("button", { name: "Save profile" })).toBeEnabled();
    fireEvent.click(screen.getByRole("button", { name: "Save profile" }));
    expect(save).toHaveBeenCalledWith(
      expect.objectContaining({ jobRoleId: catalogueProps.jobRolesState.jobRoles[0].id }),
    );
  });

  it("blocks an unresolved role until it is replaced", async () => {
    renderWithTheme(
      <ProfileForm
        {...catalogueProps}
        profile={{ ...profile, jobRoleId: "missing-role" }}
        save={vi.fn().mockResolvedValue(true)}
        saveStatus="idle"
      />,
    );

    expect(screen.getByRole("button", { name: "Save profile" })).toBeDisabled();
    expect(screen.queryByRole("button", { name: /clear job role/i })).not.toBeInTheDocument();
    const role = screen.getByRole("combobox", { name: "Job role" });
    fireEvent.focus(role);
    fireEvent.change(role, { target: { value: "Eng" } });
    fireEvent.click(await screen.findByRole("option", { name: "Engineer" }));
    expect(screen.getByRole("button", { name: "Save profile" })).toBeEnabled();
  });

  it("supports wizard copy and initial catalogue selections without making email editable", async () => {
    const save = vi.fn().mockResolvedValue(true);
    renderWithTheme(
      <ProfileForm
        initialInput={{
          jobRoleId: catalogueProps.jobRolesState.jobRoles[0].id,
          teamId: catalogueProps.teamsState.teams[0].id,
        }}
        jobRolesState={catalogueProps.jobRolesState}
        profile={profile}
        save={save}
        saveStatus="idle"
        submitLabel="Complete setup"
        teamsState={catalogueProps.teamsState}
        positionsState={catalogueProps.positionsState}
        etag={catalogueProps.etag}
        reload={catalogueProps.reload}
      />,
    );

    expect(screen.getByRole("textbox", { name: "Email" })).toHaveAttribute("readonly");
    expect(screen.getByRole("combobox", { name: "Job role" })).toHaveValue("Engineer");
    expect(screen.getByRole("combobox", { name: "Team" })).toHaveValue("Platform");
    fireEvent.click(screen.getByRole("button", { name: "Complete setup" }));

    expect(save).toHaveBeenCalledWith(
      expect.objectContaining({
        fullName: "Setup Admin",
        jobRoleId: catalogueProps.jobRolesState.jobRoles[0].id,
        teamId: catalogueProps.teamsState.teams[0].id,
      }),
    );
  });

  it.each([
    ["saved", "Your profile has been updated."],
    ["error", "We couldn’t save your profile. Please try again."],
    ["reporting-cycle", REPORTING_CYCLE_MESSAGE],
  ] as const)("renders the %s save result", (saveStatus, message) => {
    renderWithTheme(
      <ProfileForm
        {...catalogueProps}
        profile={profile}
        save={vi.fn().mockResolvedValue(saveStatus === "saved")}
        saveStatus={saveStatus}
      />,
    );

    expect(screen.getByRole("alert")).toHaveTextContent(message);
  });

  it("retains the draft after a reporting-cycle failure and hides the result after editing", async () => {
    const save = vi.fn().mockResolvedValue(false);

    function Harness() {
      const [saveStatus, setSaveStatus] = useState<ProfileSaveStatus>("idle");
      async function submit(input: ProfileDraft): Promise<boolean> {
        await save(input);
        setSaveStatus("reporting-cycle");
        return false;
      }
      return (
        <ProfileForm {...catalogueProps} profile={profile} save={submit} saveStatus={saveStatus} />
      );
    }

    renderWithTheme(<Harness />);
    const name = screen.getByRole("textbox", { name: "Full name" });
    const role = screen.getByRole("combobox", { name: "Job role" });
    fireEvent.focus(role);
    fireEvent.change(role, { target: { value: "Eng" } });
    fireEvent.click(await screen.findByRole("option", { name: "Engineer" }));
    fireEvent.change(name, { target: { value: "Draft administrator" } });
    fireEvent.click(screen.getByRole("button", { name: "Save profile" }));

    expect(await screen.findByRole("alert")).toHaveTextContent(REPORTING_CYCLE_MESSAGE);
    expect(name).toHaveValue("Draft administrator");
    expect(save).toHaveBeenCalledWith(expect.objectContaining({ fullName: "Draft administrator" }));

    fireEvent.change(name, { target: { value: "Revised administrator" } });
    await waitFor(() => expect(screen.queryByRole("alert")).toBeNull());
    expect(name).toHaveValue("Revised administrator");
  });

  it("submits ordered skills and expertise typed character-by-character", async () => {
    const save = vi.fn().mockResolvedValue(true);
    renderWithTheme(
      <ProfileForm {...catalogueProps} profile={profile} save={save} saveStatus="idle" />,
    );

    typeCharacterByCharacter(screen.getByRole("textbox", { name: "Skills" }), "Java, PostgreSQL");
    typeCharacterByCharacter(
      screen.getByRole("textbox", { name: "Areas of expertise" }),
      "Architecture, Delivery",
    );
    const role = screen.getByRole("combobox", { name: "Job role" });
    fireEvent.focus(role);
    fireEvent.change(role, { target: { value: "Eng" } });
    fireEvent.click(await screen.findByRole("option", { name: "Engineer" }));
    fireEvent.click(screen.getByRole("button", { name: "Save profile" }));

    expect(save).toHaveBeenCalledWith(
      expect.objectContaining({
        profile: expect.objectContaining({
          standard: expect.objectContaining({
            skills: ["Java", "PostgreSQL"],
            expertise: ["Architecture", "Delivery"],
          }),
        }),
      }),
    );
  });
});
