import {
  Alert,
  Box,
  Button,
  Checkbox,
  Dialog,
  DialogActions,
  DialogContent,
  DialogTitle,
  FormControl,
  FormControlLabel,
  FormHelperText,
  FormGroup,
  FormLabel,
  Stack,
  TextField,
} from "@mui/material";
import { useEffect, useMemo, useRef, useState, type FormEvent, type ReactElement } from "react";
import type { ApiRequest } from "../../auth/session";
import { REPORTING_CYCLE_MESSAGE } from "../../reporting-cycle";
import {
  ADMINISTRATOR_REQUIRED_MESSAGE,
  SELF_ADMIN_CHANGE_NOT_ALLOWED_MESSAGE,
} from "./administrator-policy";
import { JobRolePicker, type JobRoleOptionsState } from "../job-roles/job-role-picker";
import { TeamPicker, type TeamOptionsState } from "../teams/team-picker";
import type { SaveUserResult } from "./api";
import { ManagerPicker } from "./manager-picker";
import type { User, UserDraft, UserInput } from "./model";

type UserDialogProps = {
  teamsState: TeamOptionsState;
  jobRolesState: JobRoleOptionsState;
  request: ApiRequest;
  currentUserId?: string;
  onSubmit: (input: UserInput) => Promise<SaveUserResult["status"]>;
  onClose: () => void;
} & (
  | { mode: "create"; initialUser?: never; onDelete?: never }
  | { mode: "edit"; initialUser: User; onDelete: () => void }
);

export function UserDialog({
  mode,
  initialUser,
  teamsState,
  jobRolesState,
  request,
  currentUserId,
  onSubmit,
  onDelete,
  onClose,
}: UserDialogProps): ReactElement {
  const mounted = useRef(true);
  const [draft, setDraft] = useState<UserDraft>(() =>
    initialUser
      ? {
          fullName: initialUser.fullName,
          email: initialUser.email,
          managerId: initialUser.managerId,
          teamId: initialUser.teamId,
          jobRoleId: initialUser.jobRoleId,
          supplierName: initialUser.supplierName,
          roles: [...initialUser.roles],
        }
      : {
          fullName: "",
          email: "",
          managerId: null,
          teamId: null,
          jobRoleId: null,
          supplierName: null,
          roles: ["USER"],
        },
  );
  const [saving, setSaving] = useState(false);
  const [saveError, setSaveError] = useState<Exclude<SaveUserResult["status"], "success"> | null>(null);
  const teamNames = useMemo(
    () =>
      new Map(
        teamsState.status === "loaded" ? teamsState.teams.map((team) => [team.id, team.name]) : [],
      ),
    [teamsState],
  );
  const jobRoleNames = useMemo(
    () =>
      new Map(
        jobRolesState.status === "loaded"
          ? jobRolesState.jobRoles.map((role) => [role.id, role.name])
          : [],
      ),
    [jobRolesState],
  );
  const canSave =
    !saving &&
    teamsState.status === "loaded" &&
    jobRolesState.status === "loaded" &&
    (draft.teamId === null || teamNames.has(draft.teamId)) &&
    draft.jobRoleId !== null &&
    jobRoleNames.has(draft.jobRoleId);
  const preventsSelfDemotion =
    mode === "edit" &&
    initialUser.id === currentUserId &&
    (initialUser.roles.includes("ADMIN") || draft.roles.includes("ADMIN"));
  const preventsSelfDelete = mode === "edit" && initialUser.id === currentUserId;

  useEffect(() => {
    mounted.current = true;
    return () => {
      mounted.current = false;
    };
  }, []);

  function close(): void {
    if (!saving) onClose();
  }

  async function save(event: FormEvent<HTMLFormElement>): Promise<void> {
    event.preventDefault();
    if (!canSave) return;
    setSaving(true);
    setSaveError(null);
    try {
      const saved = await onSubmit(draft);
      if (!mounted.current) return;
      if (saved === "success") onClose();
      else setSaveError(saved);
    } catch {
      if (mounted.current) setSaveError("failure");
    } finally {
      if (mounted.current) setSaving(false);
    }
  }

  return (
    <Dialog aria-labelledby="user-dialog-title" fullWidth maxWidth="sm" onClose={close} open>
      <DialogTitle id="user-dialog-title">
        {mode === "create" ? "Create user" : "Edit user"}
      </DialogTitle>
      <Box component="form" onSubmit={(event) => void save(event)}>
        <DialogContent>
          <Stack spacing={2.5} sx={{ pt: 1 }}>
            {saveError !== null && (
              <Alert severity="error">
                {saveError === "reporting-cycle" ? REPORTING_CYCLE_MESSAGE
                  : saveError === "administrator-required" ? ADMINISTRATOR_REQUIRED_MESSAGE
                    : saveError === "self-admin-change-not-allowed" ? SELF_ADMIN_CHANGE_NOT_ALLOWED_MESSAGE
                      : "We couldn’t save this user. Please try again."}
              </Alert>
            )}
            <TextField
              autoFocus
              disabled={saving}
              fullWidth
              label="Name"
              onChange={(event) =>
                setDraft((current) => ({ ...current, fullName: event.target.value }))
              }
              required
              value={draft.fullName}
            />
            <TextField
              disabled={saving || mode === "edit"}
              fullWidth
              label="Email"
              onChange={
                mode === "create"
                  ? (event) => setDraft((current) => ({ ...current, email: event.target.value }))
                  : undefined
              }
              required
              type="email"
              value={draft.email}
            />
            <TextField
              disabled={saving}
              fullWidth
              label="Supplier name"
              onChange={(event) =>
                setDraft((current) => ({ ...current, supplierName: event.target.value }))
              }
              value={draft.supplierName ?? ""}
              slotProps={{ htmlInput: { maxLength: 200 } }}
            />
            <ManagerPicker
              key={mode === "edit" ? initialUser.id : "create"}
              disabled={saving}
              editedUserId={mode === "edit" ? initialUser.id : ""}
              initialManagerId={draft.managerId}
              jobRoleNames={jobRoleNames}
              onManagerIdChange={(managerId) => setDraft((current) => ({ ...current, managerId }))}
              request={request}
            />
            <TeamPicker
              disabled={saving}
              onTeamIdChange={(teamId) => setDraft((current) => ({ ...current, teamId }))}
              teamId={draft.teamId}
              teamsState={teamsState}
            />
            <JobRolePicker
              disabled={saving}
              jobRoleId={draft.jobRoleId}
              jobRolesState={jobRolesState}
              onJobRoleIdChange={(jobRoleId) => setDraft((current) => ({ ...current, jobRoleId }))}
            />
            <FormControl component="fieldset">
              <FormLabel component="legend">Roles</FormLabel>
              <FormGroup row>
                <FormControlLabel control={<Checkbox checked disabled />} label="USER" />
                <FormControlLabel
                  control={
                    <Checkbox
                      checked={draft.roles.includes("ADMIN")}
                      disabled={saving || preventsSelfDemotion}
                      onChange={(event) =>
                        setDraft((current) => ({
                          ...current,
                          roles: event.target.checked ? ["USER", "ADMIN"] : ["USER"],
                        }))
                      }
                    />
                  }
                  label="ADMIN"
                />
              </FormGroup>
              {preventsSelfDemotion && (
                <FormHelperText>You cannot remove your own administrator access.</FormHelperText>
              )}
            </FormControl>
          </Stack>
        </DialogContent>
        <DialogActions sx={{ px: 3, pb: 2.5 }}>
          {mode === "edit" && (
            <Button
              color="error"
              disabled={saving || preventsSelfDelete}
              onClick={onDelete}
              sx={{ mr: "auto" }}
            >
              Delete
            </Button>
          )}
          <Button disabled={saving} onClick={close}>
            Cancel
          </Button>
          <Button disabled={!canSave} type="submit" variant="contained">
            {saving ? "Saving…" : mode === "create" ? "Create" : "Save changes"}
          </Button>
        </DialogActions>
      </Box>
    </Dialog>
  );
}
