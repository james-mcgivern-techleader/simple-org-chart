import { fireEvent, screen } from "@testing-library/react";
import { useState } from "react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it, vi } from "vitest";

import type { CustomProfileValue, OwnerProfileDefinition } from "../../api/generated/types.gen";
import { renderWithTheme } from "../../test/render";
import { ProfileFieldEditor } from "./profile-field-editor";
import { profileDefinitions, profileIds } from "./test-profile-document";

function definition(type: NonNullable<OwnerProfileDefinition["customFieldType"]>) {
  const found = profileDefinitions.find((item) => item.customFieldType === type);
  if (!found) throw new Error(`Missing ${type} fixture`);
  return found;
}

function renderEditor(
  type: NonNullable<OwnerProfileDefinition["customFieldType"]>,
  value?: CustomProfileValue,
) {
  const onChange = vi.fn();
  function Harness() {
    const [current, setCurrent] = useState<CustomProfileValue | undefined>(value);
    return (
      <ProfileFieldEditor
        definition={definition(type)}
        onChange={(next) => {
          onChange(next);
          setCurrent((next ?? undefined) as CustomProfileValue | undefined);
        }}
        value={current}
      />
    );
  }
  renderWithTheme(<Harness />);
  return onChange;
}

describe("ProfileFieldEditor", () => {
  it.each([
    ["SHORT_TEXT", "Short text", "text"],
    ["LONG_TEXT", "Long text", "textarea"],
    ["DECIMAL", "Decimal", "text"],
    ["DATE", "Date", "date"],
    ["HTTPS_URL", "Website", "url"],
    ["EMAIL", "Contact email", "email"],
    ["PHONE", "Contact phone", "tel"],
  ] as const)("renders and edits the %s control", (type, label, expectedType) => {
    const onChange = renderEditor(type);
    const field = screen.getByLabelText(label);
    if (expectedType === "textarea") expect(field.tagName).toBe("TEXTAREA");
    else expect(field).toHaveAttribute("type", expectedType);

    const nextValue = type === "DECIMAL" ? "001.2300" : type === "DATE" ? "2026-11-30" : "value";
    fireEvent.change(field, { target: { value: nextValue } });
    expect(onChange).toHaveBeenLastCalledWith(
      expect.objectContaining({ definitionId: definition(type).id, type }),
    );
    fireEvent.change(field, { target: { value: "" } });
    expect(onChange).toHaveBeenLastCalledWith(null);
  });

  it("distinguishes absent, false, and true boolean values", () => {
    const onChange = renderEditor("BOOLEAN");
    const field = screen.getByRole("combobox", { name: "Boolean" });
    fireEvent.mouseDown(field);
    fireEvent.click(screen.getByRole("option", { name: "No" }));
    expect(onChange).toHaveBeenLastCalledWith({
      definitionId: profileIds.boolean,
      type: "BOOLEAN",
      value: false,
    });
    fireEvent.mouseDown(field);
    fireEvent.click(screen.getByRole("option", { name: "Yes" }));
    expect(onChange).toHaveBeenLastCalledWith({
      definitionId: profileIds.boolean,
      type: "BOOLEAN",
      value: true,
    });
    fireEvent.mouseDown(field);
    fireEvent.click(screen.getByRole("option", { name: "Not set" }));
    expect(onChange).toHaveBeenLastCalledWith(null);
  });

  it("edits single and multi-select values by option ID", async () => {
    const singleChange = renderEditor("SINGLE_SELECT");
    fireEvent.mouseDown(screen.getByRole("combobox", { name: "Single choice" }));
    fireEvent.click(screen.getByRole("option", { name: "Second option" }));
    expect(singleChange).toHaveBeenLastCalledWith({
      definitionId: profileIds.single,
      type: "SINGLE_SELECT",
      optionId: profileIds.secondOption,
    });

    const multiChange = vi.fn();
    function MultiHarness() {
      const [current, setCurrent] = useState<CustomProfileValue | undefined>();
      return (
        <ProfileFieldEditor
          definition={definition("MULTI_SELECT")}
          onChange={(next) => {
            multiChange(next);
            setCurrent((next ?? undefined) as CustomProfileValue | undefined);
          }}
          value={current}
        />
      );
    }
    renderWithTheme(<MultiHarness />);
    await userEvent.selectOptions(screen.getByRole("listbox", { name: "Multiple choices" }), [
      profileIds.firstOption,
      profileIds.secondOption,
    ]);
    expect(multiChange).toHaveBeenLastCalledWith({
      definitionId: profileIds.multi,
      type: "MULTI_SELECT",
      optionIds: [profileIds.firstOption, profileIds.secondOption],
    });
  });
});
