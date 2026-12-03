import { fireEvent, screen, waitFor } from "@testing-library/react";
import { useState } from "react";
import { describe, expect, it, vi } from "vitest";
import { renderWithTheme } from "../../test/render";
import { HistoryControlDialog } from "./history-control-dialog";
import { ledgerFixture } from "./history-ui-test-support";

describe("HistoryControlDialog", () => {
  it("restores focus on cancel and confirms the explicitly reviewed operation once", async () => {
    const confirm = vi.fn();
    function Harness() {
      const [open, setOpen] = useState(false);
      return (
        <>
          <button onClick={() => setOpen(true)}>Review changes</button>
          <HistoryControlDialog
            open={open}
            operation="undo"
            entries={ledgerFixture().items.slice(0, 2)}
            onClose={() => setOpen(false)}
            onConfirm={() => {
              confirm();
              setOpen(false);
            }}
          />
        </>
      );
    }
    renderWithTheme(<Harness />);
    const trigger = screen.getByRole("button", { name: "Review changes" });
    trigger.focus();
    fireEvent.click(trigger);
    expect(screen.getByRole("dialog")).toHaveTextContent(/one at a time/i);
    fireEvent.click(screen.getByRole("button", { name: "Cancel" }));
    await waitFor(() => expect(trigger).toHaveFocus());
    fireEvent.click(trigger);
    fireEvent.click(screen.getByRole("button", { name: "Confirm undo" }));
    expect(confirm).toHaveBeenCalledTimes(1);
  });
});
