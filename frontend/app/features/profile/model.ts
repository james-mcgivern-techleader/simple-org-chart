import type {
  CustomProfileValue,
  CustomValueRequest,
  OwnerProfileDefinition,
  OwnerProfileResponse,
  ProfileDocumentRequest,
  StandardProfileCommand,
} from "../../api/generated/types.gen";

export type Profile = OwnerProfileResponse;

export type ProfileDocumentDraft = Required<
  Pick<ProfileDocumentRequest, "customValues" | "hiddenDefinitionIds" | "standard">
>;

export type ProfileInput = Pick<
  Profile,
  "fullName" | "managerPositionId" | "teamId" | "jobRoleId" | "supplierName"
>;

export type ProfileDraft = ProfileInput & {
  etag: string;
  profile: ProfileDocumentDraft;
};

export type ProfileResource = { profile: Profile; etag: string };

function editableCustomValue(
  value: CustomProfileValue,
  definitions: ReadonlyMap<string, OwnerProfileDefinition>,
): CustomValueRequest | null {
  const definition = definitions.get(value.definitionId);
  if (definition?.origin !== "CUSTOM" || definition.customFieldType !== value.type) return null;
  switch (value.type) {
    case "PHONE":
      return { definitionId: value.definitionId, type: value.type, value: value.value };
    case "SHORT_TEXT":
      return { definitionId: value.definitionId, type: value.type, value: value.value };
    case "LONG_TEXT":
      return { definitionId: value.definitionId, type: value.type, value: value.value };
    case "DECIMAL":
      return { definitionId: value.definitionId, type: value.type, value: value.value };
    case "BOOLEAN":
      return { definitionId: value.definitionId, type: value.type, value: value.value };
    case "DATE":
      return { definitionId: value.definitionId, type: value.type, value: value.value };
    case "HTTPS_URL":
      return { definitionId: value.definitionId, type: value.type, value: value.value };
    case "EMAIL":
      return { definitionId: value.definitionId, type: value.type, value: value.value };
    case "SINGLE_SELECT":
      return { definitionId: value.definitionId, type: value.type, optionId: value.optionId };
    case "MULTI_SELECT":
      return { definitionId: value.definitionId, type: value.type, optionIds: value.optionIds };
  }
}

function standardDraft(profile: Profile): StandardProfileCommand {
  const standard = profile.profile.standard;
  return {
    preferredName: standard.preferredName ?? undefined,
    pronouns: standard.pronouns ?? undefined,
    location: standard.location ?? undefined,
    timeZone: standard.timeZone ?? undefined,
    phone: standard.phone ?? undefined,
    workingPattern: standard.workingPattern ?? undefined,
    responsibilities: standard.responsibilities ?? undefined,
    skills: standard.skills,
    expertise: standard.expertise,
    links: standard.links.map(({ id, type, label, url }) => ({ id, type, label, url })),
  };
}

export function toProfileDraft(profile: Profile, etag: string): ProfileDraft {
  const definitions = new Map(
    profile.profile.definitions.map((definition) => [definition.id, definition]),
  );
  const customValues = profile.profile.customValues.flatMap((value) => {
    const editable = editableCustomValue(value, definitions);
    return editable === null ? [] : [editable];
  });
  return {
    fullName: profile.fullName,
    managerPositionId: profile.managerPositionId,
    teamId: profile.teamId,
    jobRoleId: profile.jobRoleId,
    supplierName: profile.supplierName,
    etag,
    profile: {
      standard: standardDraft(profile),
      customValues,
      hiddenDefinitionIds: profile.profile.hiddenDefinitionIds.filter((id) => definitions.has(id)),
    },
  };
}

export function canonicalDecimal(input: string): string | null {
  const trimmed = input.trim();
  const match = /^([+-]?)(?:(\d+)(?:\.(\d+))?|\.(\d+))$/.exec(trimmed);
  if (!match) return null;
  const sign = match[1] === "-" ? "-" : "";
  const integer = (match[2] ?? "0").replace(/^0+(?=\d)/, "");
  const fraction = (match[3] ?? match[4] ?? "").replace(/0+$/, "");
  const magnitude = fraction.length > 0 ? `${integer}.${fraction}` : integer;
  return /^0(?:\.0+)?$/.test(magnitude) ? "0" : `${sign}${magnitude}`;
}

export function populatedCustomValue(value: CustomValueRequest | undefined): boolean {
  if (!value) return false;
  return value.type === "MULTI_SELECT" ? value.optionIds.length > 0 : true;
}

export function populatedStandardValue(
  field: keyof StandardProfileCommand,
  value: unknown,
): boolean {
  if (field === "links" && Array.isArray(value)) {
    return value.some(
      (link) =>
        typeof link === "object" &&
        link !== null &&
        (("label" in link && typeof link.label === "string" && Boolean(link.label.trim())) ||
          ("url" in link && typeof link.url === "string" && Boolean(link.url.trim()))),
    );
  }
  if (Array.isArray(value)) return value.length > 0;
  return typeof value === "string" && Boolean(value.trim());
}

export function definitionForStableKey(
  definitions: readonly OwnerProfileDefinition[],
  stableKey: string,
): OwnerProfileDefinition | undefined {
  return definitions.find((definition) => definition.stableKey === stableKey);
}
