import { fireEvent, screen, waitFor } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";

import { renderWithTheme } from "../../test/render";
import { JobRoleDeleteDialog, JobRoleDialog } from "./job-role-dialog";
import type { JobRoleInput } from "./model";

function renderEditor({
  initialValue = { name: "Director" },
  mode = "edit",
  onClose = vi.fn<() => void>(),
  onSubmit = vi.fn<(input: JobRoleInput) => Promise<boolean>>().mockResolvedValue(true),
}: {
  initialValue?: JobRoleInput;
  mode?: "create" | "edit";
  onClose?: () => void;
  onSubmit?: (input: JobRoleInput) => Promise<boolean>;
} = {}) {
  renderWithTheme(
    <JobRoleDialog
      initialValue={initialValue}
      mode={mode}
      onClose={onClose}
      onSubmit={onSubmit}
      open
    />,
  );
  return { onClose, onSubmit };
}

describe("JobRoleDialog", () => {
  it("requires a non-blank name before submitting", () => {
    const { onSubmit } = renderEditor({ initialValue: { name: "" }, mode: "create" });
    const name = screen.getByRole("textbox", { name: "Name" });
    const create = screen.getByRole("button", { name: "Create" });

    expect(create).toBeDisabled();
    fireEvent.change(name, { target: { value: "   " } });
    expect(create).toBeDisabled();
    fireEvent.submit(name.closest("form")!);
    expect(onSubmit).not.toHaveBeenCalled();

    fireEvent.change(name, { target: { value: "Architect" } });
    expect(create).toBeEnabled();
  });

  it("disables closing and repeated submission while saving", async () => {
    let resolveSave!: (saved: boolean) => void;
    const onSubmit = vi.fn().mockReturnValue(
      new Promise<boolean>((resolve) => {
        resolveSave = resolve;
      }),
    );
    const onClose = vi.fn();
    renderEditor({ onClose, onSubmit });

    fireEvent.click(screen.getByRole("button", { name: "Save changes" }));

    expect(await screen.findByRole("button", { name: "Saving…" })).toBeDisabled();
    expect(screen.getByRole("button", { name: "Cancel" })).toBeDisabled();
    expect(screen.getByRole("textbox", { name: "Name" })).toBeDisabled();
    fireEvent.click(screen.getByRole("button", { name: "Cancel" }));
    expect(onClose).not.toHaveBeenCalled();

    resolveSave(true);
    await waitFor(() => expect(onClose).toHaveBeenCalledTimes(1));
  });

  it("retains the edited draft and shows safe copy when submission fails", async () => {
    const onSubmit = vi.fn().mockResolvedValue(false);
    renderEditor({ onSubmit });
    fireEvent.change(screen.getByRole("textbox", { name: "Name" }), {
      target: { value: "Private database detail" },
    });

    fireEvent.click(screen.getByRole("button", { name: "Save changes" }));

    expect(await screen.findByRole("alert")).toHaveTextContent(
      "We couldn’t save this job role. Please try again.",
    );
    expect(screen.getByRole("textbox", { name: "Name" })).toHaveValue("Private database detail");
    expect(onSubmit).toHaveBeenCalledWith({ name: "Private database detail" });
  });

  it("treats a rejected submit as a safe failure and keeps the dialog open", async () => {
    renderEditor({ onSubmit: vi.fn().mockRejectedValue(new Error("Database detail")) });

    fireEvent.click(screen.getByRole("button", { name: "Save changes" }));

    expect(await screen.findByRole("alert")).toHaveTextContent(
      "We couldn’t save this job role. Please try again.",
    );
    expect(screen.getByRole("dialog", { name: "Edit job role" })).toBeInTheDocument();
    expect(screen.queryByText("Database detail")).toBeNull();
  });
});

describe("JobRoleDeleteDialog", () => {
  it("closes only after confirmed deletion and disables controls while pending", async () => {
    let resolveDelete!: (result: "deleted") => void;
    const onDelete = vi.fn().mockReturnValue(
      new Promise<"deleted">((resolve) => {
        resolveDelete = resolve;
      }),
    );
    const onClose = vi.fn();
    renderWithTheme(
      <JobRoleDeleteDialog
        jobRole={{ id: "role-1", name: "Director" }}
        onClose={onClose}
        onDelete={onDelete}
      />,
    );

    expect(screen.getByText("Delete Director? This action cannot be undone.")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Delete" }));

    expect(await screen.findByRole("button", { name: "Deleting…" })).toBeDisabled();
    expect(screen.getByRole("button", { name: "Cancel" })).toBeDisabled();
    fireEvent.click(screen.getByRole("button", { name: "Cancel" }));
    expect(onClose).not.toHaveBeenCalled();

    resolveDelete("deleted");
    await waitFor(() => expect(onClose).toHaveBeenCalledTimes(1));
    expect(onDelete).toHaveBeenCalledWith("role-1");
  });

  it.each([
    ["in-use" as const, "Reassign users from this job role before deleting it."],
    ["failure" as const, "We couldn’t delete this job role. Please try again."],
  ])("keeps the dialog open and shows focused copy for %s", async (outcome, message) => {
    renderWithTheme(
      <JobRoleDeleteDialog
        jobRole={{ id: "role-1", name: "Director" }}
        onClose={vi.fn()}
        onDelete={vi.fn().mockResolvedValue(outcome)}
      />,
    );

    fireEvent.click(screen.getByRole("button", { name: "Delete" }));

    expect(await screen.findByRole("alert")).toHaveTextContent(message);
    expect(screen.getByRole("dialog", { name: "Delete job role" })).toBeInTheDocument();
  });

  it("treats a rejected delete as a safe generic failure", async () => {
    renderWithTheme(
      <JobRoleDeleteDialog
        jobRole={{ id: "role-1", name: "Director" }}
        onClose={vi.fn()}
        onDelete={vi.fn().mockRejectedValue(new Error("Database detail"))}
      />,
    );

    fireEvent.click(screen.getByRole("button", { name: "Delete" }));

    expect(await screen.findByRole("alert")).toHaveTextContent(
      "We couldn’t delete this job role. Please try again.",
    );
    expect(screen.queryByText("Database detail")).toBeNull();
  });
});
