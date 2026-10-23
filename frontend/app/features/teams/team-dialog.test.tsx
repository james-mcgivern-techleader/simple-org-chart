import { fireEvent, screen, waitFor } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";

import { renderWithTheme } from "../../test/render";
import { TeamDialog } from "./team-dialog";
import type { TeamInput } from "./model";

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
    const onSubmit = vi.fn().mockReturnValue(new Promise<boolean>((resolve) => {
      resolveSave = resolve;
    }));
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
