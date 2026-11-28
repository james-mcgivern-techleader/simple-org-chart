import { fireEvent, screen, waitFor } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";

import { renderWithTheme } from "../../test/render";
import type { DeleteTeamResult } from "./api";
import { TeamDeleteDialog, TeamDialog } from "./team-dialog";
import type { TeamInput, TeamListItem } from "./model";

const initialValue = { name: "Analytics", colour: "#ffffff" };

function renderDialog({
  mode = "edit",
  onClose = vi.fn<() => void>(),
  onSubmit = vi.fn<(input: TeamInput) => Promise<boolean>>().mockResolvedValue(true),
}: {
  mode?: "create" | "edit";
  onClose?: () => void;
  onSubmit?: (input: TeamInput) => Promise<boolean>;
} = {}) {
  renderWithTheme(
    <TeamDialog
      initialValue={initialValue}
      mode={mode}
      onClose={onClose}
      onSubmit={onSubmit}
      open
    />,
  );
  return { onClose, onSubmit };
}

describe("TeamDialog", () => {
  it("accepts exactly six hexadecimal colour digits and retains invalid raw input", () => {
    renderDialog({ mode: "create" });
    const input = screen.getByRole("textbox", { name: "Hex colour" });
    const picker = screen.getByLabelText("Colour picker");

    fireEvent.change(input, { target: { value: "#12" } });
    expect(input).toHaveValue("#12");
    expect(picker).toHaveValue("#ffffff");
    expect(screen.getByText("Enter a colour in #RRGGBB format.")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Create" })).toBeDisabled();

    fireEvent.change(input, { target: { value: "#12ABef" } });
    expect(input).toHaveValue("#12ABef");
    expect(picker).toHaveValue("#12abef");
    expect(screen.queryByText("Enter a colour in #RRGGBB format.")).toBeNull();
    expect(screen.getByRole("button", { name: "Create" })).toBeEnabled();

    fireEvent.change(input, { target: { value: "#12ABef0" } });
    expect(screen.getByRole("button", { name: "Create" })).toBeDisabled();
  });

  it("disables closing and submission while the async save is pending", async () => {
    let resolveSave!: (saved: boolean) => void;
    const onSubmit = vi.fn().mockReturnValue(
      new Promise<boolean>((resolve) => {
        resolveSave = resolve;
      }),
    );
    const onClose = vi.fn();
    renderDialog({ onClose, onSubmit });

    fireEvent.click(screen.getByRole("button", { name: "Save changes" }));

    expect(await screen.findByRole("button", { name: "Saving…" })).toBeDisabled();
    expect(screen.getByRole("button", { name: "Cancel" })).toBeDisabled();
    expect(screen.getByRole("textbox", { name: "Name" })).toBeDisabled();
    fireEvent.click(screen.getByRole("button", { name: "Cancel" }));
    expect(onClose).not.toHaveBeenCalled();

    resolveSave(true);
    await waitFor(() => expect(onClose).toHaveBeenCalledTimes(1));
  });

  it("keeps edited drafts and shows safe copy when submission fails", async () => {
    const onSubmit = vi.fn().mockResolvedValue(false);
    renderDialog({ onSubmit });
    fireEvent.change(screen.getByRole("textbox", { name: "Name" }), {
      target: { value: "Private database detail" },
    });
    fireEvent.change(screen.getByRole("textbox", { name: "Hex colour" }), {
      target: { value: "#ABCDEF" },
    });

    fireEvent.click(screen.getByRole("button", { name: "Save changes" }));

    expect(await screen.findByRole("alert")).toHaveTextContent(
      "We couldn’t save this team. Please try again.",
    );
    expect(screen.queryByText("Database detail")).toBeNull();
    expect(screen.getByRole("textbox", { name: "Name" })).toHaveValue("Private database detail");
    expect(screen.getByRole("textbox", { name: "Hex colour" })).toHaveValue("#ABCDEF");
    expect(onSubmit).toHaveBeenCalledWith({ name: "Private database detail", colour: "#ABCDEF" });
  });

  it("treats a rejected submit as a safe failure and keeps the dialog open", async () => {
    renderDialog({ onSubmit: vi.fn().mockRejectedValue(new Error("Database detail")) });

    fireEvent.click(screen.getByRole("button", { name: "Save changes" }));

    expect(await screen.findByRole("alert")).toHaveTextContent(
      "We couldn’t save this team. Please try again.",
    );
    expect(screen.getByRole("dialog", { name: "Edit team" })).toBeInTheDocument();
    expect(screen.queryByText("Database detail")).toBeNull();
  });
});

describe("TeamDeleteDialog", () => {
  const team: TeamListItem = {
    id: "team-1",
    name: "Platform",
    colour: "#123456",
    teamSize: 0,
  };

  it("names the target and closes on cancellation without deleting", () => {
    const onClose = vi.fn();
    const onDelete = vi.fn<(id: string) => Promise<DeleteTeamResult>>();
    renderWithTheme(<TeamDeleteDialog team={team} onClose={onClose} onDelete={onDelete} />);

    expect(screen.getByText("Delete Platform? This action cannot be undone.")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Cancel" }));

    expect(onClose).toHaveBeenCalledTimes(1);
    expect(onDelete).not.toHaveBeenCalled();
  });

  it("submits the target once, disables both actions while pending, and closes after success", async () => {
    let resolveDelete!: (result: DeleteTeamResult) => void;
    const onDelete = vi.fn().mockReturnValue(
      new Promise<DeleteTeamResult>((resolve) => {
        resolveDelete = resolve;
      }),
    );
    const onClose = vi.fn();
    renderWithTheme(<TeamDeleteDialog team={team} onClose={onClose} onDelete={onDelete} />);

    const deleteButton = screen.getByRole("button", { name: "Delete" });
    fireEvent.click(deleteButton);
    fireEvent.click(deleteButton);

    expect(await screen.findByRole("button", { name: "Deleting…" })).toBeDisabled();
    expect(screen.getByRole("button", { name: "Cancel" })).toBeDisabled();
    expect(onDelete).toHaveBeenCalledTimes(1);
    expect(onDelete).toHaveBeenCalledWith("team-1");
    expect(onClose).not.toHaveBeenCalled();

    resolveDelete("deleted");
    await waitFor(() => expect(onClose).toHaveBeenCalledTimes(1));
  });

  it.each([
    ["in-use" as const, "Reassign users from this team before deleting it."],
    ["failure" as const, "We couldn’t delete this team. Please try again."],
  ])("keeps the dialog open and shows safe copy for %s", async (outcome, message) => {
    renderWithTheme(
      <TeamDeleteDialog
        team={team}
        onClose={vi.fn()}
        onDelete={vi.fn().mockResolvedValue(outcome)}
      />,
    );

    fireEvent.click(screen.getByRole("button", { name: "Delete" }));

    expect(await screen.findByRole("alert")).toHaveTextContent(message);
    expect(screen.getByRole("dialog", { name: "Delete team" })).toBeInTheDocument();
  });

  it("treats a rejected delete as a safe generic failure", async () => {
    renderWithTheme(
      <TeamDeleteDialog
        team={team}
        onClose={vi.fn()}
        onDelete={vi.fn().mockRejectedValue(new Error("Database detail"))}
      />,
    );

    fireEvent.click(screen.getByRole("button", { name: "Delete" }));

    expect(await screen.findByRole("alert")).toHaveTextContent(
      "We couldn’t delete this team. Please try again.",
    );
    expect(screen.queryByText("Database detail")).toBeNull();
  });
});
