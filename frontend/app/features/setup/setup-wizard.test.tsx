import { fireEvent, screen, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";

import { renderWithTheme } from "../../test/render";
import { SetupWizard } from "./setup-wizard";

const jobRoleId = "018f09e0-7c21-7a12-9c4e-1f41d80e147b";
const teamId = "018f09e0-7c21-7a12-9c4e-1f41d80e147c";
const request = vi.fn();
const refresh = vi.fn();
const createJobRole = vi.fn();
const createTeam = vi.fn();
const skipTeam = vi.fn();
const completeProfile = vi.fn();
const useProfileHook = vi.fn(() => ({
  state: {
    status: "loaded" as const,
    saveStatus: "idle" as const,
    profile: {
      id: "018f09e0-7c21-7a12-9c4e-1f41d80e147d",
      fullName: "Setup Admin",
      email: "admin@example.com",
      managerId: null,
      teamId: null,
      jobRoleId: null,
      supplierName: null,
      roles: ["USER", "ADMIN"] as const,
    },
  },
}));
const useTeamsHook = vi.fn(() => ({
  state: { status: "loaded" as const, teams: [{ id: teamId, name: "Platform", colour: "#123456" }] },
}));
const useJobRolesHook = vi.fn(() => ({
  state: { status: "loaded" as const, jobRoles: [{ id: jobRoleId, name: "Engineer" }] },
}));

vi.mock("../../auth/session-context", () => ({
  useSession: () => ({ request, refresh }),
}));
vi.mock("../profile/use-profile", () => ({
  useProfile: () => useProfileHook(),
}));
vi.mock("../teams/use-teams", () => ({
  useTeams: () => useTeamsHook(),
}));
vi.mock("../job-roles/use-job-roles", () => ({
  useJobRoles: () => useJobRolesHook(),
}));
vi.mock("./api", () => ({
  createSetupJobRole: (...args: unknown[]) => createJobRole(...args),
  createSetupTeam: (...args: unknown[]) => createTeam(...args),
  skipSetupTeam: (...args: unknown[]) => skipTeam(...args),
  completeSetupProfile: (...args: unknown[]) => completeProfile(...args),
}));

describe("SetupWizard", () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  it("shows the three fixed steps without back or close controls", () => {
    renderWithTheme(<SetupWizard setup={{ access: "OWNER", step: "JOB_ROLE" }} />);

    expect(screen.getByRole("heading", { name: "Set up your organisation" })).toBeInTheDocument();
    expect(screen.getByText("Create a job role")).toBeInTheDocument();
    expect(screen.getByText("Add a team")).toBeInTheDocument();
    expect(screen.getByText("Complete your profile")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /back|close|cancel/i })).toBeNull();
    const continueButton = screen.getByRole("button", { name: "Continue" });
    expect(continueButton).toHaveAttribute("type", "button");
    expect(continueButton.closest("form")).toBeNull();
    expect(useProfileHook).not.toHaveBeenCalled();
    expect(useTeamsHook).not.toHaveBeenCalled();
    expect(useJobRolesHook).not.toHaveBeenCalled();
  });

  it("only advances after the server accepts the job role", async () => {
    createJobRole
      .mockResolvedValueOnce({ status: "failure" })
      .mockResolvedValueOnce({ status: "success", setup: { access: "OWNER", step: "TEAM", jobRoleId } });
    renderWithTheme(<SetupWizard setup={{ access: "OWNER", step: "JOB_ROLE" }} />);

    fireEvent.change(screen.getByRole("textbox", { name: "Job role name" }), { target: { value: "Engineer" } });
    fireEvent.click(screen.getByRole("button", { name: "Continue" }));
    expect(await screen.findByRole("alert")).toHaveTextContent("We couldn’t save this step");
    expect(screen.getByRole("textbox", { name: "Job role name" })).toHaveValue("Engineer");

    fireEvent.click(screen.getByRole("button", { name: "Continue" }));
    expect(await screen.findByRole("textbox", { name: "Team name" })).toBeInTheDocument();
    expect(createJobRole).toHaveBeenLastCalledWith(request, { name: "Engineer" });
  });

  it("explains a duplicate job role and keeps the entered name", async () => {
    createJobRole.mockResolvedValue({ status: "duplicate-job-role" });
    renderWithTheme(<SetupWizard setup={{ access: "OWNER", step: "JOB_ROLE" }} />);

    const input = screen.getByRole("textbox", { name: "Job role name" });
    fireEvent.change(input, { target: { value: "CTO" } });
    fireEvent.click(screen.getByRole("button", { name: "Continue" }));

    expect(await screen.findByRole("alert")).toHaveTextContent("A job role with that name already exists.");
    expect(input).toHaveValue("CTO");
    expect(screen.queryByRole("textbox", { name: "Team name" })).toBeNull();
  });

  it("submits the job role with Enter without native form navigation", async () => {
    createJobRole.mockResolvedValue({
      status: "success",
      setup: { access: "OWNER", step: "TEAM", jobRoleId },
    });
    renderWithTheme(<SetupWizard setup={{ access: "OWNER", step: "JOB_ROLE" }} />);

    const input = screen.getByRole("textbox", { name: "Job role name" });
    fireEvent.change(input, { target: { value: "Engineer" } });
    fireEvent.keyDown(input, { key: "Enter" });

    expect(await screen.findByRole("textbox", { name: "Team name" })).toBeInTheDocument();
    expect(createJobRole).toHaveBeenCalledOnce();
  });

  it("can skip the optional team and opens the full profile with the created role selected", async () => {
    skipTeam
      .mockResolvedValueOnce({ status: "failure" })
      .mockResolvedValueOnce({
      status: "success",
      setup: { access: "OWNER", step: "PROFILE", jobRoleId },
    });
    renderWithTheme(<SetupWizard setup={{ access: "OWNER", step: "TEAM", jobRoleId }} />);

    expect(useProfileHook).not.toHaveBeenCalled();
    expect(useTeamsHook).not.toHaveBeenCalled();
    expect(useJobRolesHook).not.toHaveBeenCalled();

    fireEvent.click(screen.getByRole("button", { name: "Skip this step" }));
    expect(await screen.findByRole("alert")).toHaveTextContent("We couldn’t save this step");
    expect(useProfileHook).not.toHaveBeenCalled();
    expect(useTeamsHook).not.toHaveBeenCalled();
    expect(useJobRolesHook).not.toHaveBeenCalled();

    fireEvent.click(screen.getByRole("button", { name: "Skip this step" }));

    expect(await screen.findByRole("textbox", { name: "Full name" })).toHaveValue("Setup Admin");
    expect(screen.getByRole("textbox", { name: "Email" })).toHaveValue("admin@example.com");
    expect(screen.getByRole("textbox", { name: "Email" })).toHaveAttribute("readonly");
    expect(screen.getByRole("textbox", { name: "Supplier name" })).toBeInTheDocument();
    expect(screen.getByRole("combobox", { name: "Manager name" })).toBeInTheDocument();
    expect(screen.getByRole("combobox", { name: "Job role" })).toHaveValue("Engineer");
    expect(screen.getByRole("combobox", { name: "Team" })).toHaveValue("");
    expect(useProfileHook).toHaveBeenCalled();
    expect(useTeamsHook).toHaveBeenCalled();
    expect(useJobRolesHook).toHaveBeenCalled();
  });

  it("creates an optional team, preserves both created selections, and refreshes after completion", async () => {
    createTeam.mockResolvedValue({
      status: "success",
      setup: { access: "OWNER", step: "PROFILE", jobRoleId, teamId },
    });
    completeProfile.mockResolvedValue({
      status: "success",
      setup: { access: "OWNER", step: "COMPLETE", jobRoleId, teamId },
    });
    renderWithTheme(<SetupWizard setup={{ access: "OWNER", step: "TEAM", jobRoleId }} />);

    fireEvent.change(screen.getByRole("textbox", { name: "Team name" }), { target: { value: "Platform" } });
    fireEvent.change(screen.getByRole("textbox", { name: "Team colour" }), { target: { value: "#123456" } });
    fireEvent.click(screen.getByRole("button", { name: "Continue" }));

    expect(await screen.findByRole("combobox", { name: "Team" })).toHaveValue("Platform");
    expect(screen.getByRole("combobox", { name: "Job role" })).toHaveValue("Engineer");
    expect(screen.queryByText(/couldn’t resolve this (team|job role)/i)).toBeNull();
    expect(useProfileHook).toHaveBeenCalled();
    expect(useTeamsHook).toHaveBeenCalled();
    expect(useJobRolesHook).toHaveBeenCalled();
    fireEvent.change(screen.getByRole("textbox", { name: "Full name" }), { target: { value: "Configured Admin" } });
    fireEvent.click(screen.getByRole("button", { name: "Complete setup" }));

    await waitFor(() => expect(refresh).toHaveBeenCalledOnce());
    expect(createTeam).toHaveBeenCalledWith(request, { name: "Platform", colour: "#123456" });
    expect(completeProfile).toHaveBeenCalledWith(request, expect.objectContaining({
      fullName: "Configured Admin",
      jobRoleId,
      teamId,
    }));
  });

  it("resumes directly at the server-provided profile step", () => {
    renderWithTheme(<SetupWizard setup={{ access: "OWNER", step: "PROFILE", jobRoleId, teamId }} />);

    expect(screen.getByRole("textbox", { name: "Full name" })).toBeInTheDocument();
    expect(screen.queryByRole("textbox", { name: "Job role name" })).toBeNull();
    expect(screen.queryByRole("textbox", { name: "Team name" })).toBeNull();
  });
});
