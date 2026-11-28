import { act, fireEvent, screen, waitFor } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";

import { renderWithTheme } from "../../test/render";
import type { PositionOption } from "../positions/model";
import type { User } from "./model";
import { UserDialog } from "./user-dialog";

const ids = {
  user: "018f09e0-7c21-7a12-9c4e-1f41d80e147b",
  current: "018f09e0-7c21-7a12-9c4e-1f41d80e147c",
  vacant: "018f09e0-7c21-7a12-9c4e-1f41d80e147d",
  occupied: "018f09e0-7c21-7a12-9c4e-1f41d80e147e",
  role: "018f09e0-7c21-7a12-9c4e-1f41d80e147f",
} as const;
const ada: User = {
  id: ids.user,
  fullName: "Ada Lovelace",
  email: "ada@example.com",
  positionId: ids.current,
  supplierName: "External Partners Ltd",
  roles: ["USER"],
};
const positions: PositionOption[] = [
  {
    id: ids.current,
    managerPositionId: null,
    teamId: null,
    jobRoleId: ids.role,
    jobRoleName: "Engineer",
    teamName: null,
    occupant: { id: ids.user, fullName: ada.fullName, email: ada.email },
  },
  {
    id: ids.vacant,
    managerPositionId: null,
    teamId: null,
    jobRoleId: ids.role,
    jobRoleName: "Principal Engineer",
    teamName: null,
    occupant: null,
  },
  {
    id: ids.occupied,
    managerPositionId: null,
    teamId: null,
    jobRoleId: ids.role,
    jobRoleName: "Director",
    teamName: null,
    occupant: { id: ids.occupied, fullName: "Grace Hopper", email: "grace@example.com" },
  },
];
const positionsState = { status: "loaded" as const, positions };

describe("UserDialog", () => {
  it("submits the intended same-role vacancy using its team and manager context", async () => {
    const onSubmit = vi.fn().mockResolvedValue("success");
    const platform = {
      ...positions[1],
      teamId: ids.user,
      teamName: "Platform",
      managerPositionId: positions[0].id,
    };
    const finance = {
      ...platform,
      id: "018f09e0-7c21-7a12-9c4e-1f41d80e1480",
      teamId: ids.occupied,
      teamName: "Finance",
      managerPositionId: positions[2].id,
    };
    renderWithTheme(
      <UserDialog
        mode="create"
        onClose={vi.fn()}
        onSubmit={onSubmit}
        positionsState={{
          status: "loaded",
          positions: [positions[0], positions[2], platform, finance],
        }}
      />,
    );
    fireEvent.change(screen.getByRole("textbox", { name: "Name" }), {
      target: { value: "New Person" },
    });
    fireEvent.change(screen.getByRole("textbox", { name: "Email" }), {
      target: { value: "new@example.com" },
    });
    fireEvent.mouseDown(screen.getByRole("combobox", { name: "Position" }));
    fireEvent.click(
      screen.getByRole("option", {
        name: /Vacant — Principal Engineer.*Team: Finance.*Manager: Grace Hopper/,
      }),
    );
    expect(screen.getByRole("combobox", { name: "Position" })).toHaveValue(
      "Vacant — Principal Engineer — Team: Finance — Manager: Grace Hopper — Director",
    );
    fireEvent.click(screen.getByRole("button", { name: "Create" }));
    await waitFor(() =>
      expect(onSubmit).toHaveBeenCalledWith({
        fullName: "New Person",
        email: "new@example.com",
        positionId: finance.id,
        supplierName: null,
        roles: ["USER"],
      }),
    );
  });

  it("requires a vacant position when creating a person", async () => {
    const onSubmit = vi.fn().mockResolvedValue("success");
    renderWithTheme(
      <UserDialog
        mode="create"
        onClose={vi.fn()}
        onSubmit={onSubmit}
        positionsState={positionsState}
      />,
    );
    fireEvent.change(screen.getByRole("textbox", { name: "Name" }), {
      target: { value: "New Person" },
    });
    fireEvent.change(screen.getByRole("textbox", { name: "Email" }), {
      target: { value: "new@example.com" },
    });
    expect(screen.getByRole("button", { name: "Create" })).toBeDisabled();
    fireEvent.mouseDown(screen.getByRole("combobox", { name: "Position" }));
    expect(screen.getByRole("option", { name: "Grace Hopper — Director" })).toHaveAttribute(
      "aria-disabled",
      "true",
    );
    fireEvent.click(screen.getByRole("option", { name: "Vacant — Principal Engineer" }));
    fireEvent.click(screen.getByRole("button", { name: "Create" }));
    await waitFor(() =>
      expect(onSubmit).toHaveBeenCalledWith({
        fullName: "New Person",
        email: "new@example.com",
        positionId: ids.vacant,
        supplierName: null,
        roles: ["USER"],
      }),
    );
  });

  it("edits person fields without exposing manager, team, or job-role controls", () => {
    renderWithTheme(
      <UserDialog
        mode="edit"
        initialUser={ada}
        onClose={vi.fn()}
        onDelete={vi.fn()}
        onSubmit={vi.fn()}
        positionsState={positionsState}
      />,
    );
    expect(screen.getByRole("combobox", { name: "Position" })).toHaveValue(
      "Ada Lovelace — Engineer",
    );
    expect(screen.queryByRole("combobox", { name: "Manager name" })).toBeNull();
    expect(screen.queryByRole("combobox", { name: "Team" })).toBeNull();
    expect(screen.queryByRole("combobox", { name: "Job role" })).toBeNull();
  });

  it("requires explicit confirmation before moving to a vacancy", async () => {
    const onSubmit = vi.fn().mockResolvedValue("success");
    renderWithTheme(
      <UserDialog
        mode="edit"
        initialUser={ada}
        onClose={vi.fn()}
        onDelete={vi.fn()}
        onSubmit={onSubmit}
        positionsState={positionsState}
      />,
    );
    fireEvent.mouseDown(screen.getByRole("combobox", { name: "Position" }));
    fireEvent.click(screen.getByRole("option", { name: "Vacant — Principal Engineer" }));
    fireEvent.click(screen.getByRole("button", { name: "Save changes" }));
    expect(onSubmit).not.toHaveBeenCalled();
    const confirmation = screen.getByRole("dialog", { name: "Move user to vacant position?" });
    expect(confirmation).toHaveTextContent("current position will become vacant");
    fireEvent.click(screen.getByRole("button", { name: "Confirm move" }));
    await waitFor(() =>
      expect(onSubmit).toHaveBeenCalledWith(
        expect.objectContaining({
          positionId: ids.vacant,
        }),
      ),
    );
  });

  it("retains the draft and blocks duplicate submission while saving", async () => {
    let resolve!: (status: "failure") => void;
    const onSubmit = vi.fn(
      () =>
        new Promise<"failure">((next) => {
          resolve = next;
        }),
    );
    renderWithTheme(
      <UserDialog
        mode="edit"
        initialUser={ada}
        onClose={vi.fn()}
        onDelete={vi.fn()}
        onSubmit={onSubmit}
        positionsState={positionsState}
      />,
    );
    fireEvent.change(screen.getByRole("textbox", { name: "Name" }), {
      target: { value: "Ada Byron" },
    });
    fireEvent.click(screen.getByRole("button", { name: "Save changes" }));
    expect(screen.getByRole("button", { name: "Saving…" })).toBeDisabled();
    await act(async () => resolve("failure"));
    expect(screen.getByRole("textbox", { name: "Name" })).toHaveValue("Ada Byron");
    expect(screen.getByRole("alert")).toHaveTextContent("couldn’t save this user");
  });

  it("keeps self-administrator protections", () => {
    const administrator = { ...ada, roles: ["USER", "ADMIN"] as ("USER" | "ADMIN")[] };
    renderWithTheme(
      <UserDialog
        currentUserId={administrator.id}
        mode="edit"
        initialUser={administrator}
        onClose={vi.fn()}
        onDelete={vi.fn()}
        onSubmit={vi.fn()}
        positionsState={positionsState}
      />,
    );
    expect(screen.getByRole("checkbox", { name: "ADMIN" })).toBeDisabled();
    expect(screen.getByRole("button", { name: "Delete" })).toBeDisabled();
  });
});
