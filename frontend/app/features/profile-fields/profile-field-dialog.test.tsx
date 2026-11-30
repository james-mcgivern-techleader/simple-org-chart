import { fireEvent, screen, waitFor } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";

import type { ProfileFieldDefinitionResponse } from "../../api/generated/types.gen";
import { renderWithTheme } from "../../test/render";
import { newDefinitionDraft } from "./model";
import { ProfileFieldDialog } from "./profile-field-dialog";

const system: ProfileFieldDefinitionResponse = {
  id: "018f09e0-7c21-7a12-9c4e-1f41d80e147b",
  stableKey: "fullName",
  origin: "SYSTEM",
  systemFieldShape: "SCALAR_TEXT",
  customFieldType: null,
  label: "Full name",
  helpText: null,
  displaySection: "Identity",
  displayOrder: 0,
  active: true,
  userHideable: false,
  keyLocked: true,
  typeLocked: true,
  hideabilityLocked: true,
  deletionLocked: true,
  version: 0,
  etag: '"field-018f09e0-7c21-7a12-9c4e-1f41d80e147b-0"',
  options: [],
};

describe("ProfileFieldDialog", () => {
  it("keeps new global fields active on creation", () => {
    renderWithTheme(
      <ProfileFieldDialog
        activeCustomDefinitions={1}
        initialDraft={newDefinitionDraft("SHORT_TEXT", 1)}
        onClose={vi.fn()}
        onDelete={vi.fn()}
        onSave={vi.fn()}
      />,
    );
    expect(screen.getByRole("checkbox", { name: "Active" })).toBeChecked();
    expect(screen.getByRole("checkbox", { name: "Active" })).toBeDisabled();
  });

  it("allows another active option when archived options take the total to 100", () => {
    const draft = newDefinitionDraft("SINGLE_SELECT", 1);
    draft.options = [
      ...Array.from({ length: 99 }, (_, index) => ({
        id: null,
        label: `Active ${index + 1}`,
        displayOrder: index,
        active: true,
      })),
      {
        id: "028f09e0-7c21-7a12-9c4e-1f41d80e147b",
        label: "Archived",
        displayOrder: 99,
        active: false,
      },
    ];
    renderWithTheme(
      <ProfileFieldDialog
        activeCustomDefinitions={1}
        initialDraft={draft}
        onClose={vi.fn()}
        onDelete={vi.fn()}
        onSave={vi.fn()}
      />,
    );
    expect(screen.getByRole("button", { name: "Add option" })).toBeEnabled();
  });

  it("blocks reactivating an inactive custom field at active custom capacity", () => {
    renderWithTheme(
      <ProfileFieldDialog
        activeCustomDefinitions={100}
        definition={{
          ...system,
          origin: "CUSTOM",
          customFieldType: "SHORT_TEXT",
          active: false,
          userHideable: true,
          hideabilityLocked: false,
          deletionLocked: false,
        }}
        onClose={vi.fn()}
        onDelete={vi.fn()}
        onSave={vi.fn()}
      />,
    );
    fireEvent.click(screen.getByRole("checkbox", { name: "Active" }));
    expect(screen.getByRole("alert")).toHaveTextContent("100 active fields");
    expect(screen.getByRole("button", { name: "Save field" })).toBeDisabled();
  });

  it("locks system identity/type/hideability and does not offer deletion", () => {
    renderWithTheme(
      <ProfileFieldDialog
        activeCustomDefinitions={0}
        definition={system}
        onClose={vi.fn()}
        onDelete={vi.fn()}
        onSave={vi.fn()}
      />,
    );
    expect(screen.getByRole("textbox", { name: "Stable key" })).toBeDisabled();
    expect(screen.getByRole("combobox", { name: "Field type" })).toHaveAttribute(
      "aria-disabled",
      "true",
    );
    expect(screen.getByRole("checkbox", { name: "Users can hide this field" })).toBeDisabled();
    expect(screen.queryByRole("button", { name: "Delete field" })).toBeNull();
  });

  it("requires explicit confirmation before making populated values visible", async () => {
    const onSave = vi.fn().mockResolvedValue({ status: "success", definition: system });
    renderWithTheme(
      <ProfileFieldDialog
        activeCustomDefinitions={1}
        definition={{
          ...system,
          origin: "CUSTOM",
          customFieldType: "SHORT_TEXT",
          userHideable: true,
          hideabilityLocked: false,
          deletionLocked: false,
        }}
        onClose={vi.fn()}
        onDelete={vi.fn()}
        onSave={onSave}
      />,
    );
    fireEvent.click(screen.getByRole("checkbox", { name: "Users can hide this field" }));
    fireEvent.click(screen.getByRole("button", { name: "Save field" }));
    expect(screen.getByRole("dialog", { name: "Make this field always visible?" })).toBeVisible();
    expect(onSave).not.toHaveBeenCalled();
    fireEvent.click(screen.getByRole("button", { name: "Confirm visibility change" }));
    await waitFor(() => expect(onSave).toHaveBeenCalled());
    expect(onSave.mock.calls[0]?.[0]).toMatchObject({ confirmVisibilityChange: true });
  });

  it("keeps the edited draft visible after a stale response", async () => {
    const onSave = vi.fn().mockResolvedValue({ status: "stale" });
    renderWithTheme(
      <ProfileFieldDialog
        activeCustomDefinitions={1}
        initialDraft={newDefinitionDraft("LONG_TEXT", 2)}
        onClose={vi.fn()}
        onDelete={vi.fn()}
        onSave={onSave}
      />,
    );
    fireEvent.change(screen.getByRole("textbox", { name: "Label" }), {
      target: { value: "Biography" },
    });
    fireEvent.change(screen.getByRole("textbox", { name: "Stable key" }), {
      target: { value: "biography" },
    });
    fireEvent.change(screen.getByRole("textbox", { name: "Section" }), {
      target: { value: "About" },
    });
    fireEvent.click(screen.getByRole("button", { name: "Create field" }));
    expect(await screen.findByRole("alert")).toHaveTextContent("changed by someone else");
    expect(screen.getByRole("textbox", { name: "Label" })).toHaveValue("Biography");
  });
});
