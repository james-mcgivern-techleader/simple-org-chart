import {
  Alert,
  Box,
  Button,
  Dialog,
  DialogActions,
  DialogContent,
  DialogTitle,
  Stack,
} from "@mui/material";
import { useEffect, useRef, useState, type FormEvent } from "react";
import {
  JobRolePicker,
  type JobRoleOptionsState,
} from "../job-roles/job-role-picker";
import { TeamPicker, type TeamOptionsState } from "../teams/team-picker";
import type { Position, PositionInput } from "./model";
import { PositionPicker, type PositionOptionsState } from "./position-picker";

type Props = {
  position?: Position;
  positionsState: PositionOptionsState;
  jobRolesState: JobRoleOptionsState;
  teamsState: TeamOptionsState;
  onSubmit: (input: PositionInput) => Promise<boolean>;
  onClose: () => void;
};
export function PositionDialog({
  position,
  positionsState,
  jobRolesState,
  teamsState,
  onSubmit,
  onClose,
}: Props) {
  const [draft, setDraft] = useState<PositionInput>({
    jobRoleId: position?.jobRoleId ?? "",
    teamId: position?.teamId ?? null,
    managerPositionId: position?.managerPositionId ?? null,
  });
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState(false);
  const mounted = useRef(true);
  const submitting = useRef(false);
  useEffect(() => {
    mounted.current = true;
    return () => {
      mounted.current = false;
    };
  }, []);
  const valid =
    jobRolesState.status === "loaded" &&
    jobRolesState.jobRoles.some((role) => role.id === draft.jobRoleId) &&
    teamsState.status === "loaded" &&
    (draft.teamId === null ||
      teamsState.teams.some((team) => team.id === draft.teamId)) &&
    positionsState.status === "loaded" &&
    (draft.managerPositionId === null ||
      positionsState.positions.some(
        (candidate) =>
          candidate.id === draft.managerPositionId &&
          candidate.id !== position?.id,
      ));
  function close() {
    if (!submitting.current) onClose();
  }
  async function save(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!valid || submitting.current) return;
    submitting.current = true;
    setSaving(true);
    setError(false);
    try {
      const result = await onSubmit(draft);
      if (!mounted.current) return;
      if (result) onClose();
      else setError(true);
    } catch {
      if (mounted.current) setError(true);
    } finally {
      submitting.current = false;
      if (mounted.current) setSaving(false);
    }
  }
  return (
    <Dialog
      open
      onClose={close}
      aria-labelledby="position-dialog-title"
      fullWidth
      maxWidth="sm"
    >
      <DialogTitle id="position-dialog-title">
        {position ? "Edit position" : "Create position"}
      </DialogTitle>
      <Box component="form" onSubmit={(event) => void save(event)}>
        <DialogContent>
          <Stack spacing={2.5} sx={{ pt: 1 }}>
            {error && (
              <Alert severity="error">
                We couldn’t save this position. Check its reporting
                relationships and try again.
              </Alert>
            )}
            <JobRolePicker
              disabled={saving}
              jobRoleId={draft.jobRoleId || null}
              jobRolesState={jobRolesState}
              onJobRoleIdChange={(jobRoleId) =>
                setDraft((current) => ({ ...current, jobRoleId }))
              }
            />
            <TeamPicker
              disabled={saving}
              teamId={draft.teamId}
              teamsState={teamsState}
              onTeamIdChange={(teamId) =>
                setDraft((current) => ({ ...current, teamId }))
              }
            />
            <PositionPicker
              disabled={saving}
              label="Manager position"
              mode="manager"
              allowVacantManagers
              currentPositionId={position?.id}
              positionId={draft.managerPositionId}
              positionsState={positionsState}
              onPositionIdChange={(managerPositionId) =>
                setDraft((current) => ({ ...current, managerPositionId }))
              }
            />
          </Stack>
        </DialogContent>
        <DialogActions>
          <Button disabled={saving} onClick={close}>
            Cancel
          </Button>
          <Button variant="contained" type="submit" disabled={saving || !valid}>
            {saving ? "Saving…" : position ? "Save changes" : "Create"}
          </Button>
        </DialogActions>
      </Box>
    </Dialog>
  );
}
