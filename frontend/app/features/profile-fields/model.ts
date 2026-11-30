import type {
  ProfileFieldDefinitionRequest,
  ProfileFieldDefinitionResponse,
} from "../../api/generated/types.gen";

export const customFieldTypes = [
  "SHORT_TEXT",
  "LONG_TEXT",
  "DECIMAL",
  "BOOLEAN",
  "DATE",
  "HTTPS_URL",
  "EMAIL",
  "PHONE",
  "SINGLE_SELECT",
  "MULTI_SELECT",
] as const;

export type CustomFieldType = (typeof customFieldTypes)[number];
export type DefinitionOptionDraft = {
  id: string | null;
  label: string;
  displayOrder: number;
  active: boolean;
};
export type DefinitionDraft = {
  stableKey: string;
  type: CustomFieldType | null;
  label: string;
  helpText: string;
  displaySection: string;
  displayOrder: number;
  active: boolean;
  userHideable: boolean;
  options: DefinitionOptionDraft[];
};

export function activeCustomDefinitionCount(
  definitions: readonly ProfileFieldDefinitionResponse[],
): number {
  return definitions.filter((definition) => definition.active && definition.origin === "CUSTOM")
    .length;
}

export function newDefinitionDraft(type: CustomFieldType, displayOrder: number): DefinitionDraft {
  return {
    stableKey: "",
    type,
    label: "",
    helpText: "",
    displaySection: "Custom",
    displayOrder,
    active: true,
    userHideable: true,
    options: [],
  };
}

export function toDefinitionDraft(definition: ProfileFieldDefinitionResponse): DefinitionDraft {
  return {
    stableKey: definition.stableKey,
    type: definition.customFieldType,
    label: definition.label,
    helpText: definition.helpText ?? "",
    displaySection: definition.displaySection,
    displayOrder: definition.displayOrder,
    active: definition.active,
    userHideable: definition.userHideable,
    options: definition.options.map((option) => ({
      id: option.id,
      label: option.label,
      displayOrder: option.displayOrder,
      active: option.active,
    })),
  };
}

export function toDefinitionRequest(
  draft: DefinitionDraft,
  confirmVisibilityChange = false,
): ProfileFieldDefinitionRequest {
  return {
    stableKey: draft.stableKey.trim(),
    ...(draft.type === null ? {} : { type: draft.type }),
    label: draft.label.trim(),
    ...(draft.helpText.trim() ? { helpText: draft.helpText.trim() } : {}),
    displaySection: draft.displaySection.trim(),
    displayOrder: draft.displayOrder,
    active: draft.active,
    userHideable: draft.userHideable,
    ...(confirmVisibilityChange ? { confirmVisibilityChange: true } : {}),
    options: draft.options.map((option, index) => ({
      ...(option.id === null ? {} : { id: option.id }),
      label: option.label.trim(),
      displayOrder: index,
      active: option.active,
    })),
  };
}

export function validateDefinitionDraft(
  draft: DefinitionDraft,
  context: { activeCustomDefinitions: number; originalActive: boolean | null },
): string[] {
  const errors: string[] = [];
  if (!draft.stableKey.trim()) errors.push("Stable key is required");
  if (!draft.label.trim()) errors.push("Label is required");
  if (!draft.displaySection.trim()) errors.push("Section is required");
  if (draft.active && context.originalActive !== true && context.activeCustomDefinitions >= 100) {
    errors.push("100 active fields");
  }
  if (draft.options.filter((option) => option.active).length > 100) errors.push("100 options");
  if (draft.options.some((option) => !option.label.trim()))
    errors.push("Option labels are required");
  const select = draft.type === "SINGLE_SELECT" || draft.type === "MULTI_SELECT";
  if (!select && draft.options.length > 0) errors.push("Only select fields can have options");
  return errors;
}

export function definitionTypeLabel(definition: ProfileFieldDefinitionResponse): string {
  return definition.customFieldType ?? definition.systemFieldShape ?? "System";
}
