import type {
  OwnerProfileDefinition,
  ProfileDocumentResponse,
} from "../../api/generated/types.gen";

export const profileIds = {
  preferredName: "10000000-0000-0000-0000-000000000001",
  photo: "10000000-0000-0000-0000-000000000002",
  shortText: "20000000-0000-0000-0000-000000000001",
  longText: "20000000-0000-0000-0000-000000000002",
  decimal: "20000000-0000-0000-0000-000000000003",
  boolean: "20000000-0000-0000-0000-000000000004",
  date: "20000000-0000-0000-0000-000000000005",
  url: "20000000-0000-0000-0000-000000000006",
  email: "20000000-0000-0000-0000-000000000007",
  phone: "20000000-0000-0000-0000-000000000008",
  single: "20000000-0000-0000-0000-000000000009",
  multi: "20000000-0000-0000-0000-000000000010",
  firstOption: "30000000-0000-0000-0000-000000000001",
  secondOption: "30000000-0000-0000-0000-000000000002",
} as const;

function customDefinition(
  id: string,
  stableKey: string,
  label: string,
  customFieldType: NonNullable<OwnerProfileDefinition["customFieldType"]>,
  displayOrder: number,
): OwnerProfileDefinition {
  return {
    id,
    stableKey,
    label,
    helpText: `Help for ${label}`,
    displaySection: "Additional details",
    displayOrder,
    origin: "CUSTOM",
    systemFieldShape: null,
    customFieldType,
    userHideable: true,
    hidden: false,
    version: 0,
    options:
      customFieldType === "SINGLE_SELECT" || customFieldType === "MULTI_SELECT"
        ? [
            { id: profileIds.firstOption, label: "First option", displayOrder: 0, version: 0 },
            { id: profileIds.secondOption, label: "Second option", displayOrder: 1, version: 0 },
          ]
        : [],
  };
}

export const profileDefinitions: OwnerProfileDefinition[] = [
  {
    id: profileIds.preferredName,
    stableKey: "preferredName",
    label: "Preferred name",
    helpText: null,
    displaySection: "About you",
    displayOrder: 0,
    origin: "SYSTEM",
    systemFieldShape: "SCALAR_TEXT",
    customFieldType: null,
    userHideable: false,
    hidden: false,
    version: 0,
    options: [],
  },
  {
    id: profileIds.photo,
    stableKey: "photo",
    label: "Photo",
    helpText: null,
    displaySection: "About you",
    displayOrder: 1,
    origin: "SYSTEM",
    systemFieldShape: "PHOTO",
    customFieldType: null,
    userHideable: true,
    hidden: false,
    version: 0,
    options: [],
  },
  customDefinition(profileIds.shortText, "custom.short", "Short text", "SHORT_TEXT", 10),
  customDefinition(profileIds.longText, "custom.long", "Long text", "LONG_TEXT", 11),
  customDefinition(profileIds.decimal, "custom.decimal", "Decimal", "DECIMAL", 12),
  customDefinition(profileIds.boolean, "custom.boolean", "Boolean", "BOOLEAN", 13),
  customDefinition(profileIds.date, "custom.date", "Date", "DATE", 14),
  customDefinition(profileIds.url, "custom.url", "Website", "HTTPS_URL", 15),
  customDefinition(profileIds.email, "custom.email", "Contact email", "EMAIL", 16),
  customDefinition(profileIds.phone, "custom.phone", "Contact phone", "PHONE", 17),
  customDefinition(profileIds.single, "custom.single", "Single choice", "SINGLE_SELECT", 18),
  customDefinition(profileIds.multi, "custom.multi", "Multiple choices", "MULTI_SELECT", 19),
];

export const emptyProfileDocument = {
  standard: {
    preferredName: null,
    pronouns: null,
    location: null,
    timeZone: null,
    phone: null,
    workingPattern: null,
    responsibilities: null,
    skills: [],
    expertise: [],
    links: [],
  },
  customValues: [],
  definitions: [],
  hiddenDefinitionIds: [],
  version: 0,
  userVersion: 0,
  positionVersion: null,
  photoUrl: null,
} satisfies ProfileDocumentResponse;

export const populatedProfileDocument = {
  ...emptyProfileDocument,
  standard: { ...emptyProfileDocument.standard, preferredName: "Ada" },
  customValues: [
    { definitionId: profileIds.shortText, type: "SHORT_TEXT", value: "Compiler pioneer" },
    { definitionId: profileIds.longText, type: "LONG_TEXT", value: "Long biography" },
    { definitionId: profileIds.decimal, type: "DECIMAL", value: "1.23" },
    { definitionId: profileIds.boolean, type: "BOOLEAN", value: false },
    { definitionId: profileIds.date, type: "DATE", value: "2026-11-30" },
    { definitionId: profileIds.url, type: "HTTPS_URL", value: "https://example.test" },
    { definitionId: profileIds.email, type: "EMAIL", value: "ada@example.test" },
    {
      definitionId: profileIds.phone,
      type: "PHONE",
      value: "+44 20 1234 5678",
      digits: "442012345678",
    },
    { definitionId: profileIds.single, type: "SINGLE_SELECT", optionId: profileIds.firstOption },
    {
      definitionId: profileIds.multi,
      type: "MULTI_SELECT",
      optionIds: [profileIds.firstOption, profileIds.secondOption],
    },
  ],
  definitions: profileDefinitions,
  hiddenDefinitionIds: [profileIds.shortText],
  photoUrl: "/api/profile/photo",
} satisfies ProfileDocumentResponse;
