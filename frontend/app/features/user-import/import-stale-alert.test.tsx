import { fireEvent, screen, waitFor } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";

import { renderWithTheme } from "../../test/render";
import { ImportStaleAlert } from "./import-stale-alert";

describe("ImportStaleAlert", () => {
  it("explains the review restart and never offers stale confirmation", () => {
    renderWithTheme(
      <ImportStaleAlert busy={false} onRegenerate={vi.fn().mockResolvedValue(true)} />,
    );
    expect(screen.getByText(/organisation changed/i)).toBeInTheDocument();
    expect(screen.getByText(/restart review/i)).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Regenerate preview" })).toBeEnabled();
    expect(screen.queryByRole("button", { name: /import .* users/i })).not.toBeInTheDocument();
  });

  it("prevents duplicate regeneration while pending or externally busy", async () => {
    let resolve!: (value: boolean) => void;
    const onRegenerate = vi.fn(
      () =>
        new Promise<boolean>((next) => {
          resolve = next;
        }),
    );
    const { rerender } = renderWithTheme(
      <ImportStaleAlert busy={false} onRegenerate={onRegenerate} />,
    );
    fireEvent.click(screen.getByRole("button", { name: "Regenerate preview" }));
    expect(screen.getByRole("button", { name: "Regenerating preview…" })).toBeDisabled();
    fireEvent.click(screen.getByRole("button", { name: "Regenerating preview…" }));
    expect(onRegenerate).toHaveBeenCalledOnce();
    resolve(true);
    await waitFor(() =>
      expect(screen.getByRole("button", { name: "Regenerate preview" })).toBeEnabled(),
    );
    rerender(<ImportStaleAlert busy onRegenerate={onRegenerate} />);
    expect(screen.getByRole("button", { name: "Regenerate preview" })).toBeDisabled();
  });

  it.each(["false result", "rejection"])("shows a recoverable error after %s", async (mode) => {
    const onRegenerate =
      mode === "false result"
        ? vi.fn().mockResolvedValue(false)
        : vi.fn().mockRejectedValue(new Error("network"));
    renderWithTheme(<ImportStaleAlert busy={false} onRegenerate={onRegenerate} />);
    fireEvent.click(screen.getByRole("button", { name: "Regenerate preview" }));
    expect(await screen.findByText(/couldn’t regenerate/i)).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Regenerate preview" })).toBeEnabled();
  });
});
