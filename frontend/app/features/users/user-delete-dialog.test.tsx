import { fireEvent, screen, waitFor } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";

import { renderWithTheme } from "../../test/render";
import type { DeleteUserResult } from "./api";
import type { User } from "./model";
import { UserDeleteDialog } from "./user-delete-dialog";

const user = {
  id: "user-1",
  fullName: "Grace Hopper",
  email: "grace@example.com",
  managerId: null,
  teamId: null,
  jobRoleId: null,
  supplierName: null,
  roles: ["USER"],
} as User;

describe("UserDeleteDialog", () => {
  it("closes on cancellation without deleting the named user", () => {
    const onClose = vi.fn();
    const onDelete = vi.fn<(id: string) => Promise<DeleteUserResult>>();
    renderWithTheme(<UserDeleteDialog user={user} onClose={onClose} onDelete={onDelete} />);

    expect(screen.getByText("Delete Grace Hopper? This action cannot be undone.")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Cancel" }));

    expect(onClose).toHaveBeenCalledTimes(1);
    expect(onDelete).not.toHaveBeenCalled();
  });

  it("submits once, disables both actions while pending, and closes after deletion", async () => {
    let resolveDelete!: (result: DeleteUserResult) => void;
    const onDelete = vi.fn().mockReturnValue(new Promise<DeleteUserResult>((resolve) => {
      resolveDelete = resolve;
    }));
    const onClose = vi.fn();
    renderWithTheme(<UserDeleteDialog user={user} onClose={onClose} onDelete={onDelete} />);

    fireEvent.click(screen.getByRole("button", { name: "Delete" }));
    const pendingButton = await screen.findByRole("button", { name: "Deleting…" });
    expect(pendingButton).toBeDisabled();
    expect(screen.getByRole("button", { name: "Cancel" })).toBeDisabled();
    fireEvent.click(pendingButton);
    fireEvent.click(screen.getByRole("button", { name: "Cancel" }));
    expect(onDelete).toHaveBeenCalledTimes(1);
    expect(onDelete).toHaveBeenCalledWith("user-1");
    expect(onClose).not.toHaveBeenCalled();

    resolveDelete("deleted");
    await waitFor(() => expect(onClose).toHaveBeenCalledTimes(1));
  });

  it.each([
    ["in-use", "Reassign this user’s direct reports before deleting them."],
    ["administrator-required", "Assign another administrator before deleting this user."],
    ["self-delete", "You cannot delete your own account."],
    ["failure", "We couldn’t delete this user. Please try again."],
  ] as const)("keeps the dialog open with focused copy for %s", async (outcome, message) => {
    renderWithTheme(
      <UserDeleteDialog
        user={user}
        onClose={vi.fn()}
        onDelete={vi.fn().mockResolvedValue(outcome)}
      />,
    );

    fireEvent.click(screen.getByRole("button", { name: "Delete" }));

    expect(await screen.findByRole("alert")).toHaveTextContent(message);
    expect(screen.getByRole("dialog", { name: "Delete user" })).toBeInTheDocument();
  });

  it("treats a rejected deletion as a safe generic failure", async () => {
    renderWithTheme(
      <UserDeleteDialog
        user={user}
        onClose={vi.fn()}
        onDelete={vi.fn().mockRejectedValue(new Error("Database detail"))}
      />,
    );

    fireEvent.click(screen.getByRole("button", { name: "Delete" }));

    expect(await screen.findByRole("alert")).toHaveTextContent(
      "We couldn’t delete this user. Please try again.",
    );
    expect(screen.queryByText("Database detail")).toBeNull();
  });
});
