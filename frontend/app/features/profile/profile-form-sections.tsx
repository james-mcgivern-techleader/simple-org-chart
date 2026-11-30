import { Alert, Box, Button, Divider, MenuItem, Stack, TextField, Typography } from "@mui/material";
import type { ReactElement, ReactNode } from "react";

import type {
  CustomValueRequest,
  Link,
  OwnerProfileDefinition,
  StandardProfileCommand,
} from "../../api/generated/types.gen";
import { REPORTING_CYCLE_MESSAGE } from "../../reporting-cycle";
import { JobRolePicker } from "../job-roles/job-role-picker";
import type { JobRoleLoadState } from "../job-roles/use-job-roles";
import { PositionPicker, type PositionOptionsState } from "../positions/position-picker";
import { TeamPicker } from "../teams/team-picker";
import type { TeamLoadState } from "../teams/use-teams";
import { ProfileFieldEditor } from "./profile-field-editor";
import { ProfileVisibilityControl } from "./profile-visibility-control";
import {
  definitionForStableKey,
  populatedCustomValue,
  populatedStandardValue,
  type Profile,
  type ProfileDraft,
} from "./model";
import type { ProfileSaveStatus } from "./use-profile";

type StandardScalarKey = Exclude<keyof StandardProfileCommand, "skills" | "expertise" | "links">;

const standardScalars: Array<{
  key: StandardScalarKey;
  fallbackLabel: string;
  multiline?: boolean;
}> = [
  { key: "preferredName", fallbackLabel: "Preferred name" },
  { key: "pronouns", fallbackLabel: "Pronouns" },
  { key: "location", fallbackLabel: "Location" },
  { key: "timeZone", fallbackLabel: "Time zone" },
  { key: "phone", fallbackLabel: "Phone" },
  { key: "workingPattern", fallbackLabel: "Working pattern" },
  { key: "responsibilities", fallbackLabel: "Responsibilities", multiline: true },
];

type Updates = {
  updateCustom: (definitionId: string, value: CustomValueRequest | null) => void;
  updateHidden: (definitionId: string, hidden: boolean) => void;
  updateStandard: (field: keyof StandardProfileCommand, value: unknown) => void;
  updateStructure: (field: keyof ProfileDraft, value: string | null) => void;
};

function populatedText(value: string | null | undefined): boolean {
  return Boolean(value?.trim());
}

function visibility(
  definition: OwnerProfileDefinition | undefined,
  populated: boolean,
  hiddenIds: readonly string[],
  disabled: boolean,
  onHiddenChange: (hidden: boolean) => void,
): ReactNode {
  return definition ? (
    <ProfileVisibilityControl
      definition={definition}
      disabled={disabled}
      hidden={hiddenIds.includes(definition.id)}
      onHiddenChange={onHiddenChange}
      populated={populated}
    />
  ) : null;
}

function FieldBlock({ children, privacy }: { children: ReactNode; privacy?: ReactNode }) {
  return (
    <Stack spacing={0.5}>
      {children}
      {privacy}
    </Stack>
  );
}

export function ProfileResultAlerts({
  editedSinceResult,
  reload,
  saveStatus,
  successMessage,
}: {
  editedSinceResult: boolean;
  reload: () => Promise<boolean>;
  saveStatus: ProfileSaveStatus;
  successMessage: string;
}): ReactElement | null {
  if (editedSinceResult || saveStatus === "idle" || saveStatus === "saving") return null;
  if (saveStatus === "saved") return <Alert severity="success">{successMessage}</Alert>;
  if (saveStatus === "reporting-cycle") {
    return <Alert severity="error">{REPORTING_CYCLE_MESSAGE}</Alert>;
  }
  if (saveStatus === "precondition-required") {
    return <Alert severity="error">Reload your profile before saving again.</Alert>;
  }
  if (saveStatus === "stale") {
    return (
      <Alert
        action={
          <Button color="inherit" onClick={() => void reload()} size="small">
            Discard draft and reload
          </Button>
        }
        severity="warning"
      >
        This profile changed elsewhere. To continue, discard your draft and load the latest profile.
      </Alert>
    );
  }
  return <Alert severity="error">We couldn’t save your profile. Please try again.</Alert>;
}

export function OrganisationProfileFields({
  currentPositionReady,
  definitions,
  draft,
  jobRolesState,
  positionsState,
  profile,
  saving,
  teamsState,
  updateHidden,
  updateStructure,
}: Pick<Updates, "updateHidden" | "updateStructure"> & {
  currentPositionReady: boolean;
  definitions: OwnerProfileDefinition[];
  draft: ProfileDraft;
  jobRolesState: JobRoleLoadState;
  positionsState: PositionOptionsState;
  profile: Profile;
  saving: boolean;
  teamsState: TeamLoadState;
}): ReactElement {
  const hiddenIds = draft.profile.hiddenDefinitionIds;
  const privacyFor = (stableKey: string, populated: boolean) => {
    const definition = definitionForStableKey(definitions, stableKey);
    return visibility(definition, populated, hiddenIds, saving, (hidden) => {
      if (definition) updateHidden(definition.id, hidden);
    });
  };
  return (
    <>
      {positionsState.status === "loaded" && !currentPositionReady && (
        <Alert severity="error">We couldn’t resolve your position. Reload the page.</Alert>
      )}
      <Box>
        <Typography component="h2" variant="h5">
          Organisation details
        </Typography>
        <Typography color="text.secondary" variant="body2">
          Your role and reporting structure remain part of the organisation chart.
        </Typography>
      </Box>
      <FieldBlock privacy={privacyFor("fullName", populatedText(draft.fullName))}>
        <TextField
          disabled={saving}
          fullWidth
          label="Full name"
          onChange={(event) => updateStructure("fullName", event.target.value)}
          required
          slotProps={{ htmlInput: { maxLength: 200 } }}
          value={draft.fullName}
        />
      </FieldBlock>
      <FieldBlock privacy={privacyFor("email", populatedText(profile.email))}>
        <TextField
          fullWidth
          helperText="Your email is managed by your identity provider."
          label="Email"
          slotProps={{ htmlInput: { readOnly: true } }}
          value={profile.email}
        />
      </FieldBlock>
      <FieldBlock privacy={privacyFor("supplierName", populatedText(draft.supplierName))}>
        <TextField
          disabled={saving}
          fullWidth
          label="Supplier name"
          onChange={(event) => updateStructure("supplierName", event.target.value)}
          slotProps={{ htmlInput: { maxLength: 200 } }}
          value={draft.supplierName ?? ""}
        />
      </FieldBlock>
      <FieldBlock privacy={privacyFor("managerChain", draft.managerPositionId !== null)}>
        <PositionPicker
          currentPositionId={profile.positionId}
          disabled={saving}
          label="Manager position"
          mode="manager"
          onPositionIdChange={(value) => updateStructure("managerPositionId", value)}
          positionId={draft.managerPositionId}
          positionsState={positionsState}
        />
      </FieldBlock>
      <FieldBlock privacy={privacyFor("team", draft.teamId !== null)}>
        <TeamPicker
          disabled={saving}
          onTeamIdChange={(value) => updateStructure("teamId", value)}
          teamId={draft.teamId}
          teamsState={teamsState}
        />
      </FieldBlock>
      <FieldBlock privacy={privacyFor("jobRole", draft.jobRoleId !== null)}>
        <JobRolePicker
          disabled={saving}
          jobRoleId={draft.jobRoleId}
          jobRolesState={jobRolesState}
          onJobRoleIdChange={(value) => updateStructure("jobRoleId", value)}
        />
      </FieldBlock>
    </>
  );
}

function StandardTextFields({
  definitions,
  draft,
  saving,
  updateHidden,
  updateStandard,
}: Pick<Updates, "updateHidden" | "updateStandard"> & {
  definitions: OwnerProfileDefinition[];
  draft: ProfileDraft;
  saving: boolean;
}): ReactElement {
  return (
    <>
      {standardScalars.map(({ key, fallbackLabel, multiline }) => {
        const definition = definitionForStableKey(definitions, key);
        const value = draft.profile.standard[key] as string | undefined;
        return (
          <FieldBlock
            key={key}
            privacy={visibility(
              definition,
              populatedText(value),
              draft.profile.hiddenDefinitionIds,
              saving,
              (hidden) => definition && updateHidden(definition.id, hidden),
            )}
          >
            <TextField
              disabled={saving}
              fullWidth
              helperText={definition?.helpText}
              label={definition?.label ?? fallbackLabel}
              minRows={multiline ? 3 : undefined}
              multiline={multiline}
              onChange={(event) => updateStandard(key, event.target.value)}
              value={value ?? ""}
            />
          </FieldBlock>
        );
      })}
      {(["skills", "expertise"] as const).map((key) => {
        const definition = definitionForStableKey(definitions, key);
        const values = draft.profile.standard[key] ?? [];
        return (
          <FieldBlock
            key={key}
            privacy={visibility(
              definition,
              values.length > 0,
              draft.profile.hiddenDefinitionIds,
              saving,
              (hidden) => definition && updateHidden(definition.id, hidden),
            )}
          >
            <TextField
              disabled={saving}
              fullWidth
              helperText="Separate entries with commas."
              label={definition?.label ?? (key === "skills" ? "Skills" : "Areas of expertise")}
              onChange={(event) =>
                updateStandard(
                  key,
                  event.target.value
                    .split(",")
                    .map((entry) => entry.trim())
                    .filter(Boolean),
                )
              }
              value={values.join(", ")}
            />
          </FieldBlock>
        );
      })}
    </>
  );
}

function links(value: StandardProfileCommand["links"]): Link[] {
  return value ?? [];
}

function ProfileLinks({
  definitions,
  draft,
  saving,
  updateHidden,
  updateStandard,
}: Pick<Updates, "updateHidden" | "updateStandard"> & {
  definitions: OwnerProfileDefinition[];
  draft: ProfileDraft;
  saving: boolean;
}): ReactElement {
  const value = links(draft.profile.standard.links);
  const definition = definitionForStableKey(definitions, "links");
  return (
    <Box>
      <Typography component="h3" variant="h6">
        Profile links
      </Typography>
      <Stack spacing={1.5} sx={{ mt: 1.5 }}>
        {value.map((link, index) => (
          <Stack
            direction={{ xs: "column", md: "row" }}
            key={link.id ?? `link-${index}`}
            spacing={1}
          >
            <TextField
              disabled={saving}
              label="Link type"
              onChange={(event) => {
                const next = [...value];
                next[index] = { ...link, type: event.target.value as Link["type"] };
                updateStandard("links", next);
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
                const next = [...value];
                next[index] = { ...link, label: event.target.value };
                updateStandard("links", next);
              }}
              value={link.label ?? ""}
            />
            <TextField
              disabled={saving}
              fullWidth
              label="HTTPS URL"
              onChange={(event) => {
                const next = [...value];
                next[index] = { ...link, url: event.target.value };
                updateStandard("links", next);
              }}
              type="url"
              value={link.url ?? ""}
            />
            <Button
              color="error"
              disabled={saving}
              onClick={() =>
                updateStandard(
                  "links",
                  value.filter((_, item) => item !== index),
                )
              }
            >
              Remove link
            </Button>
          </Stack>
        ))}
        <Button
          disabled={saving}
          onClick={() => updateStandard("links", [...value, { type: "OTHER", label: "", url: "" }])}
          sx={{ alignSelf: "flex-start" }}
          variant="outlined"
        >
          Add link
        </Button>
        {visibility(
          definition,
          populatedStandardValue("links", value),
          draft.profile.hiddenDefinitionIds,
          saving,
          (hidden) => definition && updateHidden(definition.id, hidden),
        )}
      </Stack>
    </Box>
  );
}

export function DirectoryStandardFields({
  definitions,
  draft,
  saving,
  updateHidden,
  updateStandard,
}: Pick<Updates, "updateHidden" | "updateStandard"> & {
  definitions: OwnerProfileDefinition[];
  draft: ProfileDraft;
  saving: boolean;
}): ReactElement {
  return (
    <>
      <Divider />
      <Box>
        <Typography component="h2" variant="h5">
          Directory profile
        </Typography>
        <Typography color="text.secondary" sx={{ mt: 0.5 }}>
          Profile values are visible in the employee directory by default. Hiding a value only
          removes it from the employee directory. Administrators can still see it in People, and
          installation integrations use separate access rules.
        </Typography>
      </Box>
      <StandardTextFields
        definitions={definitions}
        draft={draft}
        saving={saving}
        updateHidden={updateHidden}
        updateStandard={updateStandard}
      />
      <ProfileLinks
        definitions={definitions}
        draft={draft}
        saving={saving}
        updateHidden={updateHidden}
        updateStandard={updateStandard}
      />
    </>
  );
}

export function CustomProfileFields({
  definitions,
  draft,
  saving,
  updateCustom,
  updateHidden,
}: Pick<Updates, "updateCustom" | "updateHidden"> & {
  definitions: OwnerProfileDefinition[];
  draft: ProfileDraft;
  saving: boolean;
}): ReactElement | null {
  const customDefinitions = definitions
    .filter((definition) => definition.origin === "CUSTOM")
    .sort((left, right) => left.displayOrder - right.displayOrder);
  if (customDefinitions.length === 0) return null;
  return (
    <>
      <Divider />
      <Typography component="h2" variant="h5">
        Additional details
      </Typography>
      {customDefinitions.map((definition) => {
        const value = draft.profile.customValues.find(
          (candidate) => candidate.definitionId === definition.id,
        );
        return (
          <FieldBlock
            key={definition.id}
            privacy={visibility(
              definition,
              populatedCustomValue(value),
              draft.profile.hiddenDefinitionIds,
              saving,
              (hidden) => updateHidden(definition.id, hidden),
            )}
          >
            <ProfileFieldEditor
              definition={definition}
              disabled={saving}
              onChange={(next) => updateCustom(definition.id, next)}
              value={value}
            />
          </FieldBlock>
        );
      })}
    </>
  );
}

export function PhotoPrivacy({
  definitions,
  draft,
  photoUrl,
  saving,
  updateHidden,
}: Pick<Updates, "updateHidden"> & {
  definitions: OwnerProfileDefinition[];
  draft: ProfileDraft;
  photoUrl: string | null;
  saving: boolean;
}): ReactElement | null {
  const definition = definitionForStableKey(definitions, "photo");
  return (
    <>
      {visibility(
        definition,
        photoUrl !== null,
        draft.profile.hiddenDefinitionIds,
        saving,
        (hidden) => definition && updateHidden(definition.id, hidden),
      )}
    </>
  );
}
