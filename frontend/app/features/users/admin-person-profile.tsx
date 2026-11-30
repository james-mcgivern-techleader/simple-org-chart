import {
  Alert,
  Box,
  Button,
  Checkbox,
  Chip,
  CircularProgress,
  FormControlLabel,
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
  StandardProfileCommand,
} from "../../api/generated/types.gen";
import type { ApiRequest } from "../../auth/session";
import { ProfileFieldEditor } from "../profile/profile-field-editor";
import { ProfilePhotoEditor } from "../profile/profile-photo-editor";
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
  profile,
  draft,
  onChange,
}: {
  profile: AdminPersonProfileResponse;
  draft: AdminProfileDraft;
  onChange: (field: keyof StandardProfileCommand, value: string) => void;
}): ReactElement {
  return (
    <Stack spacing={2}>
      {standardFields.map(([field, label]) => {
        const definition = profile.profile.definitions.find((item) => item.stableKey === field);
        return (
          <Stack key={field} spacing={0.75}>
            <TextField
              fullWidth
              label={label}
              multiline={field === "responsibilities"}
              minRows={field === "responsibilities" ? 3 : undefined}
              value={(draft.standard[field] as string | undefined) ?? ""}
              onChange={(event) => onChange(field, event.target.value)}
            />
            <HiddenMarker hidden={definition?.hiddenFromDirectory === true} />
          </Stack>
        );
      })}
      <TextField
        label="Skills"
        value={(draft.standard.skills ?? []).join(", ")}
        onChange={(event) => onChange("skills", event.target.value)}
      />
      <TextField
        label="Areas of expertise"
        value={(draft.standard.expertise ?? []).join(", ")}
        onChange={(event) => onChange("expertise", event.target.value)}
      />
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

  const load = useCallback(
    async (preserveDraft = false) => {
      const result = await getAdminPersonProfile(request, personId);
      if (result.status !== "success") {
        setStatus("error");
        return false;
      }
      setResource(result.resource);
      setDraft((current) =>
        preserveDraft && current ? current : draftOf(result.resource.profile),
      );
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

  function changeStandard(field: keyof StandardProfileCommand, value: string): void {
    setDraft((current) => {
      if (!current) return current;
      if (field === "skills" || field === "expertise")
        return {
          ...current,
          standard: {
            ...current.standard,
            [field]: value
              .split(",")
              .map((item) => item.trim())
              .filter(Boolean),
          },
        };
      return { ...current, standard: { ...current.standard, [field]: value || undefined } };
    });
  }

  function changeCustom(definitionId: string, value: CustomValueRequest | null): void {
    setDraft((current) =>
      current
        ? {
            ...current,
            customValues: [
              ...current.customValues.filter((item) => item.definitionId !== definitionId),
              ...(value ? [value] : []),
            ],
          }
        : current,
    );
  }

  async function save(): Promise<void> {
    if (!resource || !draft) return;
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
        <StandardFields draft={draft} onChange={changeStandard} profile={resource.profile} />
        {resource.profile.profile.definitions
          .filter((definition) => definition.origin === "CUSTOM" && definition.active)
          .map((definition) => {
            const value = draft.customValues.find(
              (candidate) => candidate.definitionId === definition.id,
            );
            return (
              <Stack key={definition.id} spacing={0.75}>
                <ProfileFieldEditor
                  definition={definition}
                  disabled={status === "saving"}
                  onChange={(next) => changeCustom(definition.id, next)}
                  value={value}
                />
                <HiddenMarker hidden={definition.hiddenFromDirectory} />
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
                      onChange={(event) =>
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
        <ProfilePhotoEditor
          fullName={resource.profile.fullName}
          photoUrl={resource.profile.profile.photoUrl}
          onUpload={async (file) =>
            (await replaceAdminProfilePhoto(request, personId, file)) && load(true)
          }
          onRemove={async () => (await deleteAdminProfilePhoto(request, personId)) && load(true)}
        />
        <Button
          disabled={status === "saving" || status === "stale"}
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
