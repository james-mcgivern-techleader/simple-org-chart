import { fireEvent, screen, waitFor } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";

import { renderWithTheme } from "../../test/render";
import { OrganisationImportStaleAlert } from "./organisation-import-stale-alert";

describe("OrganisationImportStaleAlert", () => {
  it("explains that server regeneration uses retained JSON and prevents duplicate regeneration", async () => {
    let resolve!: (value: boolean) => void;
    const onRegenerate = vi.fn(
      () =>
        new Promise<boolean>((next) => {
          resolve = next;
        }),
    );
    renderWithTheme(<OrganisationImportStaleAlert busy={false} onRegenerate={onRegenerate} />);

    expect(screen.getByRole("alert")).toHaveTextContent("retained JSON");
    const button = screen.getByRole("button", { name: "Regenerate comparison" });
    fireEvent.click(button);
    fireEvent.click(button);
    expect(onRegenerate).toHaveBeenCalledOnce();
    expect(screen.getByRole("button", { name: "Regenerating comparison…" })).toBeDisabled();
    resolve(true);
    await waitFor(() =>
      expect(screen.getByRole("button", { name: "Regenerate comparison" })).toBeEnabled(),
    );
  });

  it("announces a failed regeneration and permits a safe retry", async () => {
    const onRegenerate = vi.fn().mockResolvedValue(false);
    renderWithTheme(<OrganisationImportStaleAlert busy={false} onRegenerate={onRegenerate} />);
    fireEvent.click(screen.getByRole("button", { name: "Regenerate comparison" }));
    expect(await screen.findByRole("alert", { name: "Regeneration failed" })).toHaveTextContent(
      "couldn’t regenerate",
    );
    fireEvent.click(screen.getByRole("button", { name: "Regenerate comparison" }));
    await waitFor(() => expect(onRegenerate).toHaveBeenCalledTimes(2));
  });
});
