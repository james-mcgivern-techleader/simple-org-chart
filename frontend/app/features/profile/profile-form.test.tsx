import { fireEvent, screen } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";

import type { ApiRequest } from "../../auth/session";
import { renderWithTheme } from "../../test/render";
import { ProfileForm } from "./profile-form";
import type { Profile } from "./model";

const profile: Profile = {
  id: "018f09e0-7c21-7a12-9c4e-1f41d80e147d",
  fullName: "Setup Admin",
  email: "admin@example.com",
  managerId: null,
  teamId: null,
  jobRoleId: null,
  supplierName: null,
  roles: ["USER", "ADMIN"],
};

describe("ProfileForm", () => {
  it("supports wizard copy and initial catalogue selections without making email editable", async () => {
    const save = vi.fn().mockResolvedValue(true);
    const request: ApiRequest = vi.fn().mockResolvedValue({
      kind: "success",
      response: new Response(null, { status: 404 }),
    });
    renderWithTheme(
      <ProfileForm
        initialInput={{ jobRoleId: "role-1", teamId: "team-1" }}
        jobRolesState={{ status: "loaded", jobRoles: [{ id: "role-1", name: "Engineer" }] }}
        profile={profile}
        request={request}
        save={save}
        saveStatus="idle"
        submitLabel="Complete setup"
        teamsState={{ status: "loaded", teams: [{ id: "team-1", name: "Platform", colour: "#123456" }] }}
      />,
    );

    expect(screen.getByRole("textbox", { name: "Email" })).toHaveAttribute("readonly");
    expect(screen.getByRole("combobox", { name: "Job role" })).toHaveValue("Engineer");
    expect(screen.getByRole("combobox", { name: "Team" })).toHaveValue("Platform");
    fireEvent.click(screen.getByRole("button", { name: "Complete setup" }));

    expect(save).toHaveBeenCalledWith(expect.objectContaining({
      fullName: "Setup Admin",
      jobRoleId: "role-1",
      teamId: "team-1",
    }));
  });
});
