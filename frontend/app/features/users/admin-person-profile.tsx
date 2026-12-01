import {
  Alert,
  Box,
  Button,
  Checkbox,
  Chip,
  CircularProgress,
  FormControlLabel,
  MenuItem,
  Paper,
  Stack,
  TextField,
  Typography,
} from "@mui/material";
import { useCallback, useEffect, useMemo, useState, type ReactElement } from "react";

import type {
  AdminPersonProfileRequest,
  AdminPersonProfileResponse,
  AdminProfileDefinition,
  ArchivedProfileValueRemoval,
  CustomProfileValue,
  CustomValueRequest,
  Link,
  StandardProfileCommand,
} from "../../api/generated/types.gen";
import type { ApiRequest } from "../../auth/session";
import { ProfileFieldEditor } from "../profile/profile-field-editor";
import { ProfilePhotoEditor } from "../profile/profile-photo-editor";
import { CommaSeparatedTagField } from "../profile/comma-separated-tag-field";
import {
  deleteAdminProfilePhoto,
  getAdminPersonProfile,
  replaceAdminPersonProfile,
  replaceAdminProfilePhoto,
  type AdminProfileResource,
} from "./api";

type AdminProfileDraft = {
  standard: StandardProfileCommand;
  customValues: CustomValueRequest[];
  hiddenDefinitionIds: string[];
  archivedRemovals: ArchivedProfileValueRemoval[];
};
type ArchivedEntry = {
  definition: AdminProfileDefinition;
  label: string;
  removal: ArchivedProfileValueRemoval;
};

function customRequest(value: CustomProfileValue): CustomValueRequest {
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

function standardDraft(profile: AdminPersonProfileResponse): StandardProfileCommand {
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

function activeCustomValues(profile: AdminPersonProfileResponse): CustomValueRequest[] {
  const definitions = new Map(
    profile.profile.definitions.map((definition) => [definition.id, definition]),
  );
  return profile.profile.customValues.flatMap((value) => {
    const definition = definitions.get(value.definitionId);
    if (!definition?.active || definition.customFieldType !== value.type) return [];
    if (
      value.type === "SINGLE_SELECT" &&
      !definition.options.some((option) => option.id === value.optionId && option.active)
    )
      return [];
    if (value.type === "MULTI_SELECT") {
      const activeIds = new Set(
        definition.options.filter((option) => option.active).map((option) => option.id),
      );
      const optionIds = value.optionIds.filter((id) => activeIds.has(id));
      return optionIds.length
        ? [{ definitionId: value.definitionId, type: value.type, optionIds }]
        : [];
    }
    return [customRequest(value)];
  });
}

function draftOf(profile: AdminPersonProfileResponse): AdminProfileDraft {
  return {
    standard: standardDraft(profile),
    customValues: activeCustomValues(profile),
    hiddenDefinitionIds: [...profile.profile.hiddenDefinitionIds],
    archivedRemovals: [],
  };
}

function archivedEntries(profile: AdminPersonProfileResponse): ArchivedEntry[] {
  const definitions = new Map(
    profile.profile.definitions.map((definition) => [definition.id, definition]),
  );
  return profile.profile.customValues.flatMap((value) => {
    const definition = definitions.get(value.definitionId);
    if (!definition) return [];
    if (!definition.active)
      return [
        {
          definition,
          label: displayCustomValue(value, definition),
          removal: { definitionId: definition.id },
        },
      ];
    if (value.type === "SINGLE_SELECT") {
      const option = definition.options.find((candidate) => candidate.id === value.optionId);
      return option && !option.active
        ? [
            {
              definition,
              label: option.label,
              removal: { definitionId: definition.id, optionIds: [option.id] },
            },
          ]
        : [];
    }
    if (value.type === "MULTI_SELECT") {
      const inactive = definition.options.filter(
        (option) => !option.active && value.optionIds.includes(option.id),
      );
      return inactive.length
        ? [
            {
              definition,
              label: inactive.map((option) => option.label).join(", "),
              removal: {
                definitionId: definition.id,
                optionIds: inactive.map((option) => option.id),
              },
            },
          ]
        : [];
    }
    return [];
  });
}

function displayCustomValue(value: CustomProfileValue, definition: AdminProfileDefinition): string {
  if (value.type === "SINGLE_SELECT")
    return (
      definition.options.find((option) => option.id === value.optionId)?.label ?? value.optionId
    );
  if (value.type === "MULTI_SELECT")
    return value.optionIds
      .map((id) => definition.options.find((option) => option.id === id)?.label ?? id)
      .join(", ");
  if (value.type === "BOOLEAN") return value.value ? "Yes" : "No";
  return value.value;
}

function HiddenMarker({ hidden }: { hidden: boolean }): ReactElement | null {
  return hidden ? <Chip color="warning" label="Hidden from Directory" size="small" /> : null;
}

function activeDefinition(
  profile: AdminPersonProfileResponse,
  stableKey: string,
): AdminProfileDefinition | undefined {
  return profile.profile.definitions.find(
    (definition) => definition.active && definition.stableKey === stableKey,
  );
}

function hiddenInDraft(
  draft: AdminProfileDraft,
  definition: AdminProfileDefinition | undefined,
): boolean {
  return definition !== undefined && draft.hiddenDefinitionIds.includes(definition.id);
}

function removeHiddenDefinition(
  hiddenDefinitionIds: string[],
  definitionId: string | undefined,
): string[] {
  return definitionId === undefined
    ? hiddenDefinitionIds
    : hiddenDefinitionIds.filter((id) => id !== definitionId);
}

const standardFields = [
  ["preferredName", "Preferred name"],
  ["pronouns", "Pronouns"],
  ["location", "Location"],
  ["timeZone", "Time zone"],
  ["phone", "Phone"],
  ["workingPattern", "Working pattern"],
  ["responsibilities", "Responsibilities"],
] as const;

function StandardFields({
  resource,
  draft,
  saving,
  onChange,
}: {
  resource: AdminProfileResource;
  draft: AdminProfileDraft;
  saving: boolean;
  onChange: (field: keyof StandardProfileCommand, value: string | string[] | Link[]) => void;
}): ReactElement {
  const profile = resource.profile;
  return (
    <Stack spacing={2}>
      {standardFields.map(([field, label]) => {
        const definition = activeDefinition(profile, field);
        return (
          <Stack key={field} spacing={0.75}>
            <TextField
              disabled={saving}
              fullWidth
              label={label}
              multiline={field === "responsibilities"}
              minRows={field === "responsibilities" ? 3 : undefined}
              value={(draft.standard[field] as string | undefined) ?? ""}
              onChange={(event) => onChange(field, event.target.value)}
            />
            <HiddenMarker hidden={hiddenInDraft(draft, definition)} />
          </Stack>
        );
      })}
      {(["skills", "expertise"] as const).map((field) => {
        const label = field === "skills" ? "Skills" : "Areas of expertise";
        const definition = activeDefinition(profile, field);
        return (
          <Stack
            aria-label={`${label} directory value`}
            component="fieldset"
            key={field}
            spacing={0.75}
          >
            <CommaSeparatedTagField
              disabled={saving}
              label={label}
              onValuesChange={(nextValues) => onChange(field, nextValues)}
              resetKey={resource.etag}
              values={draft.standard[field] ?? []}
            />
            <HiddenMarker hidden={hiddenInDraft(draft, definition)} />
          </Stack>
        );
      })}
    </Stack>
  );
}

function ReadOnlyDirectoryValue({
  definition,
  draft,
  label,
  value,
}: {
  definition: AdminProfileDefinition | undefined;
  draft: AdminProfileDraft;
  label: string;
  value: string;
}): ReactElement {
  return (
    <Stack aria-label={`${label} directory value`} component="fieldset" spacing={0.75}>
      <Typography sx={{ fontWeight: 700 }}>{label}</Typography>
      <Typography>{value}</Typography>
      <HiddenMarker hidden={hiddenInDraft(draft, definition)} />
    </Stack>
  );
}

function ProfileLinks({
  draft,
  profile,
  saving,
  onChange,
}: {
  draft: AdminProfileDraft;
  profile: AdminPersonProfileResponse;
  saving: boolean;
  onChange: (links: Link[]) => void;
}): ReactElement {
  const links = draft.standard.links ?? [];
  const definition = activeDefinition(profile, "links");
  return (
    <Stack aria-label="Links directory value" component="fieldset" spacing={1.5}>
      <Typography component="legend" sx={{ fontWeight: 700 }}>
        Profile links
      </Typography>
      {links.map((link, index) => (
        <Stack direction={{ xs: "column", md: "row" }} key={link.id ?? `link-${index}`} spacing={1}>
          <TextField
            disabled={saving}
            label="Link type"
            onChange={(event) => {
              const next = [...links];
              next[index] = { ...link, type: event.target.value as Link["type"] };
              onChange(next);
            }}
            select
            value={link.type ?? "OTHER"}
          >
            {["SLACK", "TEAMS", "LINKEDIN", "INTERNAL", "OTHER"].map((type) => (
              <MenuItem key={type} value={type}>
                {type}
              </MenuItem>
            ))}
          </TextField>
          <TextField
            disabled={saving}
            fullWidth
            label="Link label"
            onChange={(event) => {
              const next = [...links];
              next[index] = { ...link, label: event.target.value };
              onChange(next);
            }}
            value={link.label ?? ""}
          />
          <TextField
            disabled={saving}
            fullWidth
            label="HTTPS URL"
            onChange={(event) => {
              const next = [...links];
              next[index] = { ...link, url: event.target.value };
              onChange(next);
            }}
            type="url"
            value={link.url ?? ""}
          />
          <Button
            color="error"
            disabled={saving}
            onClick={() => onChange(links.filter((_, item) => item !== index))}
          >
            Remove link
          </Button>
        </Stack>
      ))}
      <Button
        disabled={saving}
        onClick={() => onChange([...links, { type: "OTHER", label: "", url: "" }])}
        sx={{ alignSelf: "flex-start" }}
        variant="outlined"
      >
        Add link
      </Button>
      <HiddenMarker hidden={hiddenInDraft(draft, definition)} />
    </Stack>
  );
}

function buildRequest(
  resource: AdminProfileResource,
  draft: AdminProfileDraft,
): AdminPersonProfileRequest {
  return {
    fullName: resource.profile.fullName,
    email: resource.profile.email,
    ...(resource.profile.supplierName === null
      ? {}
      : { supplierName: resource.profile.supplierName }),
    profile: {
      standard: draft.standard,
      customValues: draft.customValues,
      hiddenDefinitionIds: draft.hiddenDefinitionIds,
    },
    archivedRemovals: draft.archivedRemovals,
  };
}

// eslint-disable-next-line max-lines-per-function -- one boundary owns the complete versioned administrator profile draft
export function AdminPersonProfile({
  personId,
  request,
}: {
  personId: string;
  request: ApiRequest;
}): ReactElement {
  const [resource, setResource] = useState<AdminProfileResource | null>(null);
  const [draft, setDraft] = useState<AdminProfileDraft | null>(null);
  const [status, setStatus] = useState<"loading" | "ready" | "saving" | "stale" | "error">(
    "loading",
  );
  const [photoBusy, setPhotoBusy] = useState(false);

  const load = useCallback(
    async (preserveDraft = false, removeHiddenDefinitionId?: string) => {
      const result = await getAdminPersonProfile(request, personId);
      if (result.status !== "success") {
        setStatus("error");
        return false;
      }
      setResource(result.resource);
      setDraft((current) => {
        if (!preserveDraft || !current) return draftOf(result.resource.profile);
        return removeHiddenDefinitionId === undefined
          ? current
          : {
              ...current,
              hiddenDefinitionIds: removeHiddenDefinition(
                current.hiddenDefinitionIds,
                removeHiddenDefinitionId,
              ),
            };
      });
      setStatus("ready");
      return true;
    },
    [personId, request],
  );

  useEffect(() => {
    let active = true;
    void getAdminPersonProfile(request, personId).then((result) => {
      if (!active) return;
      if (result.status === "success") {
        setResource(result.resource);
        setDraft(draftOf(result.resource.profile));
        setStatus("ready");
      } else setStatus("error");
    });
    return () => {
      active = false;
    };
  }, [personId, request]);

  const archived = useMemo(() => (resource ? archivedEntries(resource.profile) : []), [resource]);
  if (status === "loading") return <CircularProgress aria-label="Loading directory profile" />;
  if (!resource || !draft)
    return <Alert severity="error">We couldn’t load this directory profile.</Alert>;
  const mutationLocked = status === "saving" || photoBusy;

  function changeStandard(
    field: keyof StandardProfileCommand,
    value: string | string[] | Link[],
  ): void {
    if (mutationLocked) return;
    const profile = resource?.profile;
    if (!profile) return;
    setDraft((current) => {
      if (!current) return current;
      const definition = activeDefinition(profile, field);
      const nextValue =
        field === "skills" || field === "expertise"
          ? Array.isArray(value)
            ? value
            : []
          : field === "links"
            ? value
            : String(value) || undefined;
      const populated = Array.isArray(nextValue)
        ? nextValue.length > 0
        : Boolean(nextValue?.trim());
      return {
        ...current,
        standard: { ...current.standard, [field]: nextValue },
        hiddenDefinitionIds: populated
          ? current.hiddenDefinitionIds
          : removeHiddenDefinition(current.hiddenDefinitionIds, definition?.id),
      };
    });
  }

  function changeCustom(definitionId: string, value: CustomValueRequest | null): void {
    if (mutationLocked) return;
    setDraft((current) =>
      current
        ? {
            ...current,
            customValues: [
              ...current.customValues.filter((item) => item.definitionId !== definitionId),
              ...(value ? [value] : []),
            ],
            hiddenDefinitionIds: value
              ? current.hiddenDefinitionIds
              : removeHiddenDefinition(current.hiddenDefinitionIds, definitionId),
          }
        : current,
    );
  }

  async function save(): Promise<void> {
    if (!resource || !draft || status !== "ready" || photoBusy) return;
    setStatus("saving");
    const result = await replaceAdminPersonProfile(
      request,
      personId,
      resource.etag,
      buildRequest(resource, draft),
    );
    if (result.status === "success") {
      setResource(result.resource);
      setDraft(draftOf(result.resource.profile));
      setStatus("ready");
    } else setStatus(result.status === "stale" ? "stale" : "error");
  }

  return (
    <Paper elevation={0} sx={{ border: "1px solid", borderColor: "divider", mt: 3, p: 2.5 }}>
      <Stack spacing={2.5}>
        <Typography component="h2" variant="h5">
          Directory profile
        </Typography>
        {status === "stale" && (
          <Alert severity="warning">
            This profile changed by someone else. Close and reopen it before saving again.
          </Alert>
        )}
        {status === "error" && (
          <Alert severity="error">We couldn’t update this directory profile.</Alert>
        )}
        <ReadOnlyDirectoryValue
          definition={activeDefinition(resource.profile, "email")}
          draft={draft}
          label="Email"
          value={resource.profile.email}
        />
        {resource.profile.supplierName !== null && (
          <ReadOnlyDirectoryValue
            definition={activeDefinition(resource.profile, "supplierName")}
            draft={draft}
            label="Supplier name"
            value={resource.profile.supplierName}
          />
        )}
        <StandardFields
          draft={draft}
          onChange={changeStandard}
          resource={resource}
          saving={mutationLocked}
        />
        <ProfileLinks
          draft={draft}
          onChange={(links) => changeStandard("links", links)}
          profile={resource.profile}
          saving={mutationLocked}
        />
        {resource.profile.profile.definitions
          .filter((definition) => definition.origin === "CUSTOM" && definition.active)
          .map((definition) => {
            const value = draft.customValues.find(
              (candidate) => candidate.definitionId === definition.id,
            );
            return (
              <Stack key={definition.id} spacing={0.75}>
                <ProfileFieldEditor
                  definition={{
                    ...definition,
                    options: definition.options.filter((option) => option.active),
                  }}
                  disabled={mutationLocked}
                  onChange={(next) => changeCustom(definition.id, next)}
                  value={value}
                />
                <HiddenMarker hidden={hiddenInDraft(draft, definition)} />
              </Stack>
            );
          })}
        {archived.length > 0 && (
          <Stack aria-label="Archived profile values" component="fieldset" spacing={1}>
            <Typography component="legend" sx={{ fontWeight: 700 }}>
              Archived profile values
            </Typography>
            {archived.map((entry) => (
              <Box key={`${entry.definition.id}-${entry.label}`}>
                <Typography>
                  {entry.definition.label}: {entry.label}
                </Typography>
                <Chip label="Archived" size="small" />
                <FormControlLabel
                  control={
                    <Checkbox
                      checked={draft.archivedRemovals.some(
                        (removal) =>
                          removal.definitionId === entry.removal.definitionId &&
                          JSON.stringify(removal.optionIds ?? []) ===
                            JSON.stringify(entry.removal.optionIds ?? []),
                      )}
                      disabled={mutationLocked}
                      onChange={(event) =>
                        !mutationLocked &&
                        setDraft((current) =>
                          !current
                            ? current
                            : {
                                ...current,
                                archivedRemovals: event.target.checked
                                  ? [...current.archivedRemovals, entry.removal]
                                  : current.archivedRemovals.filter(
                                      (removal) =>
                                        removal.definitionId !== entry.removal.definitionId,
                                    ),
                              },
                        )
                      }
                    />
                  }
                  label={`Remove ${entry.definition.label}`}
                />
              </Box>
            ))}
          </Stack>
        )}
        <Stack aria-label="Photo directory value" component="fieldset" spacing={0.75}>
          <ProfilePhotoEditor
            disabled={status !== "ready"}
            fullName={resource.profile.fullName}
            onOperationChange={setPhotoBusy}
            photoUrl={resource.profile.profile.photoUrl}
            onUpload={async (file) => {
              if (status !== "ready" || photoBusy) return false;
              return (await replaceAdminProfilePhoto(request, personId, file)) && load(true);
            }}
            onRemove={async () => {
              if (status !== "ready" || photoBusy) return false;
              const removed = await deleteAdminProfilePhoto(request, personId);
              if (!removed) return false;
              return load(true, activeDefinition(resource.profile, "photo")?.id);
            }}
          />
          <HiddenMarker
            hidden={hiddenInDraft(draft, activeDefinition(resource.profile, "photo"))}
          />
        </Stack>
        <Button
          disabled={mutationLocked || status === "stale"}
          onClick={() => void save()}
          type="button"
          variant="contained"
        >
          {status === "saving" ? "Saving…" : "Save directory profile"}
        </Button>
      </Stack>
    </Paper>
  );
}
