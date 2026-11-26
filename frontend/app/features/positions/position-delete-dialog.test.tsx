import { act, fireEvent, screen, waitFor } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";
import { renderWithTheme } from "../../test/render";
import { PositionDeleteDialog } from "./position-delete-dialog";
import { deferred, options } from "./test-support";
describe("PositionDeleteDialog", () => {
  it.each([
    [options[1], false, /Reassign or delete the occupant/],
    [options[0], true, /Reassign reporting positions/],
  ] as const)(
    "explains an ineligible deletion",
    (position, hasReports, guidance) => {
      const remove = vi.fn();
      renderWithTheme(
        <PositionDeleteDialog
          position={position}
          hasReports={hasReports}
          onDelete={remove}
          onClose={vi.fn()}
        />,
      );
      expect(screen.getByRole("alert")).toHaveTextContent(guidance);
      expect(screen.getByRole("button", { name: "Delete" })).toBeDisabled();
      expect(remove).not.toHaveBeenCalled();
    },
  );
  it("cancels without sending a delete", () => {
    const remove = vi.fn();
    const close = vi.fn();
    renderWithTheme(
      <PositionDeleteDialog
        position={options[0]}
        hasReports={false}
        onDelete={remove}
        onClose={close}
      />,
    );
    fireEvent.click(screen.getByRole("button", { name: "Cancel" }));
    expect(close).toHaveBeenCalledOnce();
    expect(remove).not.toHaveBeenCalled();
  });
  it.each([
    ["occupied", /Reassign or delete the occupant/],
    ["has-reports", /Reassign reporting positions/],
    ["failure", /couldn’t delete/],
  ] as const)(
    "retains confirmation with specific %s guidance",
    async (result, guidance) => {
      const close = vi.fn();
      renderWithTheme(
        <PositionDeleteDialog
          position={options[0]}
          hasReports={false}
          onDelete={vi.fn().mockResolvedValue(result)}
          onClose={close}
        />,
      );
      fireEvent.click(screen.getByRole("button", { name: "Delete" }));
      expect(await screen.findByRole("alert")).toHaveTextContent(guidance);
      expect(close).not.toHaveBeenCalled();
    },
  );
  it("closes only after successful deletion and blocks duplicate requests", async () => {
    const pending = deferred<"deleted">();
    const close = vi.fn();
    renderWithTheme(
      <PositionDeleteDialog
        position={options[0]}
        hasReports={false}
        onDelete={() => pending.promise}
        onClose={close}
      />,
    );
    fireEvent.click(screen.getByRole("button", { name: "Delete" }));
    expect(screen.getByRole("button", { name: "Deleting…" })).toBeDisabled();
    expect(screen.getByRole("button", { name: "Cancel" })).toBeDisabled();
    await act(async () => pending.resolve("deleted"));
    await waitFor(() => expect(close).toHaveBeenCalledOnce());
  });
});
