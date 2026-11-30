import { describe, expect, it } from "vitest";

import type { ProfileFieldDefinitionResponse } from "../../api/generated/types.gen";
import {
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

  it("enforces the active-definition and select-option limits before submission", () => {
    const scalar = newDefinitionDraft("SHORT_TEXT", 100);
    expect(validateDefinitionDraft(scalar, { activeDefinitions: 100, creating: true })).toContain(
      "100 active fields",
    );
    const select = newDefinitionDraft("SINGLE_SELECT", 0);
    select.options = Array.from({ length: 101 }, (_, index) => ({
      id: null,
      label: `Choice ${index + 1}`,
      displayOrder: index,
      active: true,
    }));
    expect(validateDefinitionDraft(select, { activeDefinitions: 1, creating: true })).toContain(
      "100 options",
    );
  });
});
