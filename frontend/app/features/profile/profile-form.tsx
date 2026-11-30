import { Button, Paper, Stack } from "@mui/material";
import { useMemo, useState, type FormEvent, type ReactElement } from "react";

import type {
  CustomValueRequest,
  OwnerProfileDefinition,
  StandardProfileCommand,
} from "../../api/generated/types.gen";
import type { JobRoleLoadState } from "../job-roles/use-job-roles";
import type { PositionOptionsState } from "../positions/position-picker";
import type { TeamLoadState } from "../teams/use-teams";
import {
  CustomProfileFields,
  DirectoryStandardFields,
  OrganisationProfileFields,
  PhotoPrivacy,
  ProfileResultAlerts,
} from "./profile-form-sections";
import { definitionForStableKey, toProfileDraft, type Profile, type ProfileDraft } from "./model";
import type { ProfileSaveStatus } from "./use-profile";

export type ProfileFormProps = {
  etag: string;
  profile: Profile;
  saveStatus: ProfileSaveStatus;
  save: (input: ProfileDraft) => Promise<boolean>;
  reload: () => Promise<boolean>;
  teamsState: TeamLoadState;
  jobRolesState: JobRoleLoadState;
  positionsState: PositionOptionsState;
  initialInput?: Partial<
    Pick<ProfileDraft, "fullName" | "managerPositionId" | "teamId" | "jobRoleId" | "supplierName">
  >;
  submitLabel?: string;
  successMessage?: string;
};

function initialDraft(
  profile: Profile,
  etag: string,
  initialInput?: ProfileFormProps["initialInput"],
): ProfileDraft {
  return { ...toProfileDraft(profile, etag), ...initialInput };
}

function populatedText(value: string | null | undefined): boolean {
  return Boolean(value?.trim());
}

function populatedStandardValue(value: unknown): boolean {
  return Array.isArray(value)
    ? value.length > 0
    : typeof value === "string" && populatedText(value);
}

function useDraftController(
  profile: Profile,
  etag: string,
  initialInput?: ProfileFormProps["initialInput"],
) {
  const definitions = profile.profile.definitions;
  const [draftState, setDraftState] = useState(() => ({
    sourceProfile: profile,
    sourceEtag: etag,
    input: initialDraft(profile, etag, initialInput),
  }));
  const [dirty, setDirty] = useState(false);
  const [editedSinceResult, setEditedSinceResult] = useState(false);
  if (draftState.sourceProfile !== profile || draftState.sourceEtag !== etag) {
    setDraftState((current) => ({
      sourceProfile: profile,
      sourceEtag: etag,
      input: dirty ? { ...current.input, etag } : initialDraft(profile, etag, initialInput),
    }));
  }

  function mutate(update: (current: ProfileDraft) => ProfileDraft): void {
    setDraftState((current) => ({ ...current, input: update(current.input) }));
    setDirty(true);
    setEditedSinceResult(true);
  }

  function updateStructure(field: keyof ProfileDraft, value: string | null): void {
    mutate((current) => {
      const definition =
        field === "supplierName" ? definitionForStableKey(definitions, "supplierName") : undefined;
      return {
        ...current,
        [field]: value,
        profile:
          definition && !populatedText(value)
            ? {
                ...current.profile,
                hiddenDefinitionIds: current.profile.hiddenDefinitionIds.filter(
                  (id) => id !== definition.id,
                ),
              }
            : current.profile,
      };
    });
  }

  function updateStandard(field: keyof StandardProfileCommand, value: unknown): void {
    mutate((current) => {
      const definition = definitionForStableKey(definitions, field);
      return {
        ...current,
        profile: {
          ...current.profile,
          standard: { ...current.profile.standard, [field]: value },
          hiddenDefinitionIds:
            definition && !populatedStandardValue(value)
              ? current.profile.hiddenDefinitionIds.filter((id) => id !== definition.id)
              : current.profile.hiddenDefinitionIds,
        },
      };
    });
  }

  function updateCustom(definitionId: string, value: CustomValueRequest | null): void {
    mutate((current) => {
      const customValues = current.profile.customValues.filter(
        (candidate) => candidate.definitionId !== definitionId,
      );
      if (value) customValues.push(value);
      return {
        ...current,
        profile: {
          ...current.profile,
          customValues,
          hiddenDefinitionIds: value
            ? current.profile.hiddenDefinitionIds
            : current.profile.hiddenDefinitionIds.filter((id) => id !== definitionId),
        },
      };
    });
  }

  function updateHidden(definitionId: string, hidden: boolean): void {
    mutate((current) => ({
      ...current,
      profile: {
        ...current.profile,
        hiddenDefinitionIds: hidden
          ? [...new Set([...current.profile.hiddenDefinitionIds, definitionId])]
          : current.profile.hiddenDefinitionIds.filter((id) => id !== definitionId),
      },
    }));
  }

  return {
    draft: draftState.input,
    editedSinceResult,
    finishSave: (success: boolean) => success && setDirty(false),
    startSave: () => setEditedSinceResult(false),
    updateCustom,
    updateHidden,
    updateStandard,
    updateStructure,
  };
}

// eslint-disable-next-line complexity -- catalogue readiness is intentionally explicit
export function ProfileForm({
  profile,
  etag,
  saveStatus,
  save,
  reload,
  teamsState,
  jobRolesState,
  positionsState,
  initialInput,
  submitLabel = "Save profile",
  successMessage = "Your profile has been updated.",
}: ProfileFormProps): ReactElement {
  const controller = useDraftController(profile, etag, initialInput);
  const { draft } = controller;
  const definitions: OwnerProfileDefinition[] = profile.profile.definitions;
  const saving = saveStatus === "saving";
  const cataloguesReady =
    teamsState.status === "loaded" &&
    jobRolesState.status === "loaded" &&
    positionsState.status === "loaded";
  const jobRoleNames = useMemo(
    () =>
      new Map(
        jobRolesState.status === "loaded"
          ? jobRolesState.jobRoles.map((jobRole) => [jobRole.id, jobRole.name])
          : [],
      ),
    [jobRolesState],
  );
  const roleReady = draft.jobRoleId !== null && jobRoleNames.has(draft.jobRoleId);
  const teamReady =
    draft.teamId === null ||
    (teamsState.status === "loaded" && teamsState.teams.some((team) => team.id === draft.teamId));
  const currentPositionReady =
    profile.positionId === null ||
    (positionsState.status === "loaded" &&
      positionsState.positions.some((position) => position.id === profile.positionId));
  const managerReady =
    draft.managerPositionId === null ||
    (positionsState.status === "loaded" &&
      positionsState.positions.some((position) => position.id === draft.managerPositionId));
  const canSubmit =
    cataloguesReady &&
    roleReady &&
    teamReady &&
    currentPositionReady &&
    managerReady &&
    draft.fullName.trim().length > 0 &&
    !saving;

  async function submit(event: FormEvent<HTMLFormElement>): Promise<void> {
    event.preventDefault();
    if (!canSubmit) return;
    controller.startSave();
    controller.finishSave(await save(draft));
  }

  return (
    <Paper
      component="form"
      elevation={0}
      onSubmit={(event) => void submit(event)}
      sx={{ border: "1px solid", borderColor: "divider", p: { xs: 2.5, sm: 4 } }}
    >
      <Stack spacing={3}>
        <ProfileResultAlerts
          editedSinceResult={controller.editedSinceResult}
          reload={reload}
          saveStatus={saveStatus}
          successMessage={successMessage}
        />
        <OrganisationProfileFields
          currentPositionReady={currentPositionReady}
          definitions={definitions}
          draft={draft}
          jobRolesState={jobRolesState}
          positionsState={positionsState}
          profile={profile}
          saving={saving}
          teamsState={teamsState}
          updateHidden={controller.updateHidden}
          updateStructure={controller.updateStructure}
        />
        <DirectoryStandardFields
          definitions={definitions}
          draft={draft}
          saving={saving}
          updateHidden={controller.updateHidden}
          updateStandard={controller.updateStandard}
        />
        <CustomProfileFields
          definitions={definitions}
          draft={draft}
          saving={saving}
          updateCustom={controller.updateCustom}
          updateHidden={controller.updateHidden}
        />
        <PhotoPrivacy
          definitions={definitions}
          draft={draft}
          photoUrl={profile.profile.photoUrl}
          saving={saving}
          updateHidden={controller.updateHidden}
        />
        <Button
          disabled={!canSubmit}
          sx={{ alignSelf: "flex-start" }}
          type="submit"
          variant="contained"
        >
          {saving ? "Saving…" : submitLabel}
        </Button>
      </Stack>
    </Paper>
  );
}
