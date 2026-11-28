import { fireEvent, screen } from "@testing-library/react";
import { useState } from "react";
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
  it("renders an empty required combobox for an unselected role", () => {
    renderPicker({ status: "loaded", jobRoles: roles });

    expect(screen.getByRole("combobox", { name: "Job role" })).toBeRequired();
  });

  it("selects and directly replaces roles without exposing a clear action", async () => {
    const onChange = renderPicker({ status: "loaded", jobRoles: roles }, roles[0].id);
    const input = screen.getByRole("combobox", { name: "Job role" });
    expect(input).toHaveValue("Engineer");
    expect(input).toBeRequired();
    expect(screen.queryByRole("button", { name: /clear(?: job role)?/i })).not.toBeInTheDocument();

    fireEvent.focus(input);
    fireEvent.change(input, { target: { value: "Des" } });
    fireEvent.click(await screen.findByRole("option", { name: "Designer" }));
    expect(onChange).toHaveBeenCalledTimes(1);
    expect(onChange).toHaveBeenCalledWith("designer");
  });

  it("populates a preselected role when the catalogue finishes loading", () => {
    const onJobRoleIdChange = vi.fn();

    function Harness() {
      const [jobRolesState, setJobRolesState] = useState<JobRoleOptionsState>({
        status: "loading",
      });
      return (
        <>
          <JobRolePicker
            disabled={false}
            jobRoleId={roles[0].id}
            jobRolesState={jobRolesState}
            onJobRoleIdChange={onJobRoleIdChange}
          />
          <button
            onClick={() => setJobRolesState({ status: "loaded", jobRoles: roles })}
            type="button"
          >
            Finish loading
          </button>
        </>
      );
    }

    renderWithTheme(<Harness />);

    expect(screen.getByRole("combobox", { name: "Job role" })).toHaveValue("");
    fireEvent.click(screen.getByRole("button", { name: "Finish loading" }));

    expect(screen.getByRole("combobox", { name: "Job role" })).toHaveValue("Engineer");
    expect(onJobRoleIdChange).not.toHaveBeenCalled();
  });

  it("does not clear a selected role through keyboard or adornment interactions", () => {
    const onChange = renderPicker({ status: "loaded", jobRoles: roles }, roles[0].id);
    const input = screen.getByRole("combobox", { name: "Job role" });

    fireEvent.keyDown(input, { key: "Escape" });
    fireEvent.keyDown(input, { key: "Backspace" });
    const clearButton = screen.queryByRole("button", { name: /clear/i });
    if (clearButton !== null) {
      fireEvent.click(clearButton);
    }

    expect(onChange).not.toHaveBeenCalledWith(null);
  });

  it.each([
    [{ status: "loading" } as JobRoleOptionsState],
    [{ status: "error" } as JobRoleOptionsState],
  ])("disables selection while the catalogue is unavailable", (state) => {
    renderPicker(state);
    expect(screen.getByRole("combobox", { name: "Job role" })).toBeDisabled();
  });

  it("reports and preserves an unresolved ID without an action button", () => {
    const onChange = renderPicker({ status: "loaded", jobRoles: roles }, "missing-role");
    expect(screen.getByRole("alert")).toHaveTextContent(
      "We couldn’t resolve this job role. Reload the page or contact an administrator.",
    );
    expect(onChange).not.toHaveBeenCalled();
    expect(screen.queryByRole("button", { name: /clear/i })).not.toBeInTheDocument();
  });

  it("shows a load error when no role is assigned", () => {
    renderPicker({ status: "error" });
    expect(screen.getByRole("alert")).toHaveTextContent("couldn’t load job roles");
  });
});
