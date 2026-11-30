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
import {
  definitionForStableKey,
  populatedStandardValue,
  toProfileDraft,
  type Profile,
  type ProfileDraft,
  type ProfileResource,
} from "./model";
import type { ProfileSaveStatus } from "./use-profile";

export type ProfileFormProps = {
  etag: string;
  externalBusy?: boolean;
  profile: Profile;
  saveStatus: ProfileSaveStatus;
  save: (input: ProfileDraft) => Promise<ProfileResource | boolean>;
  reload: () => Promise<boolean>;
  teamsState: TeamLoadState;
  jobRolesState: JobRoleLoadState;
  positionsState: PositionOptionsState;
  photoRevision?: number;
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

function photoDefinitionId(profile: Profile): string | undefined {
  return definitionForStableKey(profile.profile.definitions, "photo")?.id;
}

function reconcilePhotoPrivacy(
  draft: ProfileDraft,
  previousProfile: Profile,
  nextProfile: Profile,
  etag: string,
): ProfileDraft {
  const previousPhotoId = photoDefinitionId(previousProfile);
  const nextPhotoId = photoDefinitionId(nextProfile);
  const photoIds = new Set(
    [previousPhotoId, nextPhotoId].filter((id): id is string => Boolean(id)),
  );
  const hiddenDefinitionIds = draft.profile.hiddenDefinitionIds.filter((id) => !photoIds.has(id));
  if (
    nextPhotoId &&
    nextProfile.profile.photoUrl !== null &&
    nextProfile.profile.hiddenDefinitionIds.includes(nextPhotoId)
  ) {
    hiddenDefinitionIds.push(nextPhotoId);
  }
  return {
    ...draft,
    etag,
    profile: { ...draft.profile, hiddenDefinitionIds },
  };
}

function useDraftController(
  profile: Profile,
  etag: string,
  photoRevision: number,
  initialInput?: ProfileFormProps["initialInput"],
) {
  const definitions = profile.profile.definitions;
  const [draftState, setDraftState] = useState(() => ({
    sourceProfile: profile,
    sourceEtag: etag,
    sourcePhotoRevision: photoRevision,
    input: initialDraft(profile, etag, initialInput),
  }));
  const [dirty, setDirty] = useState(false);
  const [editedSinceResult, setEditedSinceResult] = useState(false);
  if (
    draftState.sourceProfile !== profile ||
    draftState.sourceEtag !== etag ||
    draftState.sourcePhotoRevision !== photoRevision
  ) {
    setDraftState((current) => ({
      sourceProfile: profile,
      sourceEtag: etag,
      sourcePhotoRevision: photoRevision,
      input: dirty
        ? current.sourcePhotoRevision === photoRevision
          ? current.input
          : reconcilePhotoPrivacy(current.input, current.sourceProfile, profile, etag)
        : initialDraft(profile, etag, initialInput),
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
            definition && !populatedStandardValue(field, value)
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

  function discardDraft(): void {
    setDraftState({
      sourceProfile: profile,
      sourceEtag: etag,
      sourcePhotoRevision: photoRevision,
      input: initialDraft(profile, etag, initialInput),
    });
    setDirty(false);
    setEditedSinceResult(false);
  }

  function finishSave(result: ProfileResource | boolean): void {
    if (!result) return;
    if (typeof result === "object") {
      setDraftState({
        sourceProfile: result.profile,
        sourceEtag: result.etag,
        sourcePhotoRevision: photoRevision,
        input: initialDraft(result.profile, result.etag, initialInput),
      });
    }
    setDirty(false);
  }

  return {
    draft: draftState.input,
    discardDraft,
    editedSinceResult,
    finishSave,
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
  externalBusy = false,
  saveStatus,
  save,
  reload,
  teamsState,
  jobRolesState,
  positionsState,
  photoRevision = 0,
  initialInput,
  submitLabel = "Save profile",
  successMessage = "Your profile has been updated.",
}: ProfileFormProps): ReactElement {
  const controller = useDraftController(profile, etag, photoRevision, initialInput);
  const { draft } = controller;
  const definitions: OwnerProfileDefinition[] = profile.profile.definitions;
  const saving = saveStatus === "saving";
  const mutationLocked = saving || externalBusy;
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
    saveStatus !== "stale" &&
    !mutationLocked;

  async function discardStaleDraftAndReload(): Promise<boolean> {
    controller.discardDraft();
    return reload();
  }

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
          reload={discardStaleDraftAndReload}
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
          saving={mutationLocked}
          teamsState={teamsState}
          updateHidden={controller.updateHidden}
          updateStructure={controller.updateStructure}
        />
        <DirectoryStandardFields
          definitions={definitions}
          draft={draft}
          saving={mutationLocked}
          updateHidden={controller.updateHidden}
          updateStandard={controller.updateStandard}
        />
        <CustomProfileFields
          definitions={definitions}
          draft={draft}
          saving={mutationLocked}
          updateCustom={controller.updateCustom}
          updateHidden={controller.updateHidden}
        />
        <PhotoPrivacy
          definitions={definitions}
          draft={draft}
          photoUrl={profile.profile.photoUrl}
          saving={mutationLocked}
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
