import { fireEvent, screen, within } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";

import { renderWithTheme } from "../../test/render";
import type { OrganisationImportDraft } from "./model";
import { TeamColourResolutionStep } from "./team-colour-resolution-step";

const draft: OrganisationImportDraft = {
  id: "018f1f4e-7b2a-7c00-8000-000000000001",
  etag: '"draft:1"',
  existingEmailStrategy: "ERROR",
  capturedOrganisationRevision: 1,
  issues: [],
  resolutionsComplete: false,
  teamColourDecisions: [],
  teamColourConflicts: [
    { teamName: "Engineering", currentColour: "#2563eb", importedColour: "#4f46e5" },
    { teamName: "Support", currentColour: "#0ea5e9", importedColour: "#0891b2" },
  ],
};

describe("TeamColourResolutionStep", () => {
  it("locks individual colour choices while a save is busy", () => {
    const saved = {
      ...draft,
      teamColourDecisions: [
        { ...draft.teamColourConflicts[0], resolution: "KEEP_CURRENT" as const },
      ],
    };
    renderWithTheme(<TeamColourResolutionStep busy draft={saved} onContinue={vi.fn()} />);
    const current = screen.getByRole("radio", { name: "Keep current #2563eb" });
    const imported = screen.getByRole("radio", { name: "Use imported #4f46e5" });
    expect(current).toBeDisabled();
    expect(imported).toBeDisabled();
    expect(screen.getByRole("radio", { name: "Skip existing person fields" })).toBeDisabled();
    fireEvent.keyDown(current, { key: "ArrowRight" });
    expect(current).toBeChecked();
  });

  it("requires an explicit labelled radio choice for every exact colour tuple", () => {
    renderWithTheme(<TeamColourResolutionStep busy={false} draft={draft} onContinue={vi.fn()} />);

    const engineering = screen.getByRole("group", { name: "Engineering colour decision" });
    const current = within(engineering).getByRole("radio", { name: "Keep current #2563eb" });
    const imported = within(engineering).getByRole("radio", { name: "Use imported #4f46e5" });
    expect(current).not.toBeChecked();
    expect(imported).not.toBeChecked();
    expect(screen.getByRole("button", { name: "Review import" })).toBeDisabled();
    expect(screen.getByTestId("colour-swatch-Engineering-current")).toHaveStyle({
      backgroundColor: "#2563eb",
    });
    expect(screen.getByTestId("colour-swatch-Engineering-imported")).toHaveStyle({
      backgroundColor: "#4f46e5",
    });

    current.focus();
    fireEvent.keyDown(current, { key: "ArrowLeft" });
    expect(imported).toBeChecked();
    expect(document.activeElement).toBe(imported);
    fireEvent.keyDown(imported, { key: "ArrowRight" });
    expect(current).toBeChecked();
    expect(document.activeElement).toBe(current);
  });

  it("fills every row with a bulk action and submits the captured resolution tuples", () => {
    const onContinue = vi.fn();
    renderWithTheme(
      <TeamColourResolutionStep busy={false} draft={draft} onContinue={onContinue} />,
    );

    fireEvent.click(screen.getByRole("button", { name: "Use all imported" }));
    expect(screen.getByRole("button", { name: "Review import" })).toBeEnabled();
    fireEvent.click(screen.getByRole("button", { name: "Review import" }));

    expect(onContinue).toHaveBeenCalledWith(
      [
        { ...draft.teamColourConflicts[0], resolution: "USE_IMPORTED" },
        { ...draft.teamColourConflicts[1], resolution: "USE_IMPORTED" },
      ],
      "ERROR",
    );
  });
});
