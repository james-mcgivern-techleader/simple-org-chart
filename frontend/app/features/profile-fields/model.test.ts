import { describe, expect, it } from "vitest";

import type { ProfileFieldDefinitionResponse } from "../../api/generated/types.gen";
import {
  activeCustomDefinitionCount,
  customFieldTypes,
  newDefinitionDraft,
  toDefinitionDraft,
  toDefinitionRequest,
  validateDefinitionDraft,
} from "./model";

const id = "018f09e0-7c21-7a12-9c4e-1f41d80e147b";
const existing: ProfileFieldDefinitionResponse = {
  id,
  stableKey: "languages",
  origin: "CUSTOM",
  systemFieldShape: null,
  customFieldType: "MULTI_SELECT",
  label: "Languages",
  helpText: "Languages used at work",
  displaySection: "Expertise",
  displayOrder: 7,
  active: true,
  userHideable: true,
  keyLocked: true,
  typeLocked: true,
  hideabilityLocked: false,
  deletionLocked: false,
  version: 3,
  etag: '"field-018f09e0-7c21-7a12-9c4e-1f41d80e147b-3"',
  options: [
    {
      id: "028f09e0-7c21-7a12-9c4e-1f41d80e147b",
      label: "English",
      displayOrder: 0,
      active: true,
      version: 0,
    },
  ],
};

describe("profile field definition model", () => {
  it.each(customFieldTypes)("creates active, user-hideable %s definitions by default", (type) => {
    const draft = newDefinitionDraft(type, 4);
    expect(draft).toMatchObject({ type, active: true, userHideable: true, displayOrder: 4 });
    expect(draft.options).toEqual([]);
  });

  it("preserves option identity and emits the explicit visibility confirmation", () => {
    const draft = toDefinitionDraft(existing);
    draft.userHideable = false;
    draft.options[0].active = false;
    expect(toDefinitionRequest(draft, true)).toEqual({
      stableKey: "languages",
      type: "MULTI_SELECT",
      label: "Languages",
      helpText: "Languages used at work",
      displaySection: "Expertise",
      displayOrder: 7,
      active: true,
      userHideable: false,
      confirmVisibilityChange: true,
      options: [
        {
          id: "028f09e0-7c21-7a12-9c4e-1f41d80e147b",
          label: "English",
          displayOrder: 0,
          active: false,
        },
      ],
    });
  });

  it("enforces the active custom-definition limit without charging system fields", () => {
    const scalar = newDefinitionDraft("SHORT_TEXT", 100);
    expect(
      validateDefinitionDraft(scalar, { activeCustomDefinitions: 99, originalActive: null }),
    ).not.toContain("100 active fields");
    expect(
      validateDefinitionDraft(scalar, { activeCustomDefinitions: 100, originalActive: null }),
    ).toContain("100 active fields");
  });

  it("allows an inactive custom definition to reactivate when 99 are active", () => {
    const draft = toDefinitionDraft({ ...existing, active: false });
    draft.active = true;
    expect(
      validateDefinitionDraft(draft, { activeCustomDefinitions: 99, originalActive: false }),
    ).not.toContain("100 active fields");
  });

  it("blocks an inactive custom definition from reactivating when 100 are active", () => {
    const draft = toDefinitionDraft({ ...existing, active: false });
    draft.active = true;
    expect(
      validateDefinitionDraft(draft, { activeCustomDefinitions: 100, originalActive: false }),
    ).toContain("100 active fields");
  });

  it("allows edits to an already-active custom definition when 100 are active", () => {
    const draft = toDefinitionDraft(existing);
    draft.label = "Updated languages";
    expect(
      validateDefinitionDraft(draft, { activeCustomDefinitions: 100, originalActive: true }),
    ).not.toContain("100 active fields");
  });

  it("excludes system and inactive custom definitions from active custom capacity", () => {
    expect(
      activeCustomDefinitionCount([
        existing,
        { ...existing, id: "system", origin: "SYSTEM", customFieldType: null },
        { ...existing, id: "inactive", active: false },
      ]),
    ).toBe(1);
  });

  it("counts only active select options toward the option limit", () => {
    const select = newDefinitionDraft("SINGLE_SELECT", 0);
    select.options = [
      ...Array.from({ length: 100 }, (_, index) => ({
        id: null,
        label: `Active ${index + 1}`,
        displayOrder: index,
        active: true,
      })),
      ...Array.from({ length: 25 }, (_, index) => ({
        id: `archived-${index}`,
        label: `Archived ${index + 1}`,
        displayOrder: index + 100,
        active: false,
      })),
    ];
    expect(
      validateDefinitionDraft(select, { activeCustomDefinitions: 1, originalActive: null }),
    ).not.toContain("100 options");
    select.options.push({
      id: null,
      label: "One too many",
      displayOrder: 125,
      active: true,
    });
    expect(
      validateDefinitionDraft(select, { activeCustomDefinitions: 1, originalActive: null }),
    ).toContain("100 options");
  });
});
