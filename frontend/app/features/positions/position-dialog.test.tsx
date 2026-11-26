import { act, fireEvent, screen, waitFor } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";
import { renderWithTheme } from "../../test/render";
import { PositionDialog } from "./position-dialog";
import {
  deferred,
  ids,
  jobRolesState,
  options,
  teamsState,
} from "./test-support";
const base = {
  positionsState: { status: "loaded" as const, positions: options },
  jobRolesState,
  teamsState,
};
describe("PositionDialog", () => {
  it("submits the intended same-name manager using the occupant email", async () => {
    const submit = vi.fn().mockResolvedValue(true);
    const duplicate = { ...options[1], id: "018f09e0-7c21-7a12-9c4e-1f41d80e1490",
      occupant: { ...options[1].occupant!, id: "018f09e0-7c21-7a12-9c4e-1f41d80e1491", email: "other.ada@example.com" } };
    renderWithTheme(<PositionDialog {...base} positionsState={{ status: "loaded", positions: [...options, duplicate] }} onSubmit={submit} onClose={vi.fn()} />);
    fireEvent.mouseDown(screen.getByRole("combobox", { name: "Job role" }));
    fireEvent.click(screen.getByRole("option", { name: "Engineer" }));
    fireEvent.mouseDown(screen.getByRole("combobox", { name: "Manager position" }));
    fireEvent.click(screen.getByRole("option", { name: /Ada Lovelace.*other.ada@example.com/ }));
    expect(screen.getByRole("combobox", { name: "Manager position" })).toHaveValue("Ada Lovelace (other.ada@example.com) — Engineer — Team: Platform — Manager: Vacant — Director");
    fireEvent.click(screen.getByRole("button", { name: "Create" }));
    await waitFor(() => expect(submit).toHaveBeenCalledWith({ jobRoleId: ids.otherRole, teamId: null, managerPositionId: duplicate.id }));
  });

  it("requires a resolved role and submits optional team and manager references", async () => {
    const submit = vi.fn().mockResolvedValue(true);
    renderWithTheme(
      <PositionDialog {...base} onSubmit={submit} onClose={vi.fn()} />,
    );
    expect(screen.getByRole("button", { name: "Create" })).toBeDisabled();
    fireEvent.mouseDown(screen.getByRole("combobox", { name: "Job role" }));
    fireEvent.click(screen.getByRole("option", { name: "Engineer" }));
    fireEvent.mouseDown(screen.getByRole("combobox", { name: "Team" }));
    fireEvent.click(screen.getByRole("option", { name: "Platform" }));
    fireEvent.mouseDown(
      screen.getByRole("combobox", { name: "Manager position" }),
    );
    fireEvent.click(screen.getByRole("option", { name: "Vacant — Director" }));
    fireEvent.click(screen.getByRole("button", { name: "Create" }));
    await waitFor(() =>
      expect(submit).toHaveBeenCalledWith({
        jobRoleId: ids.otherRole,
        teamId: ids.team,
        managerPositionId: ids.vacant,
      }),
    );
  });
  it("includes vacant managers but excludes self while editing", () => {
    renderWithTheme(
      <PositionDialog
        {...base}
        position={options[1]}
        onSubmit={vi.fn()}
        onClose={vi.fn()}
      />,
    );
    fireEvent.mouseDown(
      screen.getByRole("combobox", { name: "Manager position" }),
    );
    expect(
      screen.getByRole("option", { name: "Vacant — Director" }),
    ).toBeEnabled();
    expect(
      screen.queryByRole("option", { name: "Ada Lovelace — Engineer" }),
    ).toBeNull();
  });
  it("retains the draft on failure and disables repeat submissions and dismissal while saving", async () => {
    const pending = deferred<boolean>();
    const close = vi.fn();
    const submit = vi.fn().mockReturnValue(pending.promise);
    renderWithTheme(
      <PositionDialog
        {...base}
        position={options[1]}
        onSubmit={submit}
        onClose={close}
      />,
    );
    fireEvent.click(screen.getByRole("button", { name: "Clear team" }));
    fireEvent.click(screen.getByRole("button", { name: "Save changes" }));
    expect(screen.getByRole("button", { name: "Saving…" })).toBeDisabled();
    expect(screen.getByRole("button", { name: "Cancel" })).toBeDisabled();
    await act(async () => pending.resolve(false));
    expect(screen.getByRole("alert")).toHaveTextContent("couldn’t save");
    expect(screen.getByRole("combobox", { name: "Team" })).toHaveValue("");
    expect(screen.getByRole("combobox", { name: "Job role" })).toHaveValue(
      "Engineer",
    );
    expect(close).not.toHaveBeenCalled();
  });
  it("does not save unresolved catalogue references", () => {
    renderWithTheme(
      <PositionDialog
        {...base}
        position={{ ...options[1], jobRoleId: ids.user }}
        onSubmit={vi.fn()}
        onClose={vi.fn()}
      />,
    );
    expect(screen.getByRole("button", { name: "Save changes" })).toBeDisabled();
  });
});
