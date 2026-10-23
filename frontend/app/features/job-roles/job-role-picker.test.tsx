import { fireEvent, screen } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";

import { renderWithTheme } from "../../test/render";
import { JobRolePicker, type JobRoleOptionsState } from "./job-role-picker";

const roles = [
  { id: "engineer", name: "Engineer" },
  { id: "designer", name: "Designer" },
];

function renderPicker(
  jobRolesState: JobRoleOptionsState,
  jobRoleId: string | null = null,
  disabled = false,
) {
  const onJobRoleIdChange = vi.fn();
  renderWithTheme(
    <JobRolePicker
      disabled={disabled}
      jobRoleId={jobRoleId}
      jobRolesState={jobRolesState}
      onJobRoleIdChange={onJobRoleIdChange}
    />,
  );
  return onJobRoleIdChange;
}

describe("JobRolePicker", () => {
  it("selects and explicitly clears a role", async () => {
    const onChange = renderPicker({ status: "loaded", jobRoles: roles }, roles[0].id);
    const input = screen.getByRole("combobox", { name: "Job role" });
    expect(input).toHaveValue("Engineer");

    fireEvent.focus(input);
    fireEvent.change(input, { target: { value: "Des" } });
    fireEvent.click(await screen.findByRole("option", { name: "Designer" }));
    expect(onChange).toHaveBeenCalledWith("designer");

    fireEvent.click(screen.getByRole("button", { name: "Clear job role" }));
    expect(onChange).toHaveBeenLastCalledWith(null);
  });

  it.each([
    [{ status: "loading" } as JobRoleOptionsState],
    [{ status: "error" } as JobRoleOptionsState],
  ])("disables selection while the catalogue is unavailable", (state) => {
    renderPicker(state);
    expect(screen.getByRole("combobox", { name: "Job role" })).toBeDisabled();
  });

  it("preserves an unresolved ID until it is explicitly cleared", () => {
    const onChange = renderPicker({ status: "loaded", jobRoles: roles }, "missing-role");
    expect(screen.getByRole("alert")).toHaveTextContent("couldn’t resolve this job role");
    expect(onChange).not.toHaveBeenCalled();

    fireEvent.click(screen.getByRole("button", { name: "Clear job role" }));
    expect(onChange).toHaveBeenCalledWith(null);
  });

  it("shows a load error when no role is assigned", () => {
    renderPicker({ status: "error" });
    expect(screen.getByRole("alert")).toHaveTextContent("couldn’t load job roles");
  });
});
