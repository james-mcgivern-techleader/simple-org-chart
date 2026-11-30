import {
  Alert,
  Box,
  Button,
  Checkbox,
  Dialog,
  DialogActions,
  DialogContent,
  DialogContentText,
  DialogTitle,
  FormControl,
  FormControlLabel,
  FormGroup,
  FormHelperText,
  FormLabel,
  Stack,
  TextField,
} from "@mui/material";
import { useEffect, useRef, useState, type FormEvent, type ReactElement } from "react";

import type { ApiRequest } from "../../auth/session";
import { PositionPicker, type PositionOptionsState } from "../positions/position-picker";
import { AdminPersonProfile } from "./admin-person-profile";
import {
  ADMINISTRATOR_REQUIRED_MESSAGE,
  SELF_ADMIN_CHANGE_NOT_ALLOWED_MESSAGE,
} from "./administrator-policy";
import type { SaveUserResult } from "./api";
import type { User, UserDraft, UserInput } from "./model";

type UserDialogProps = {
  positionsState: PositionOptionsState;
  currentUserId?: string;
  onSubmit: (input: UserInput) => Promise<SaveUserResult["status"]>;
  onClose: () => void;
  profileRequest?: ApiRequest;
} & (
  | { mode: "create"; initialUser?: never; initialPositionId?: string; onDelete?: never }
  | { mode: "edit"; initialUser: User; initialPositionId?: never; onDelete: () => void }
);

// eslint-disable-next-line max-lines-per-function, complexity -- legacy complexity debt
export function UserDialog({
  mode,
  initialUser,
  initialPositionId,
  positionsState,
  currentUserId,
  onSubmit,
  onDelete,
  onClose,
  profileRequest,
}: UserDialogProps): ReactElement {
  const mounted = useRef(true);
  const [draft, setDraft] = useState<UserDraft>(() =>
    initialUser
      ? {
          fullName: initialUser.fullName,
          email: initialUser.email,
          positionId: initialUser.positionId,
          supplierName: initialUser.supplierName,
          roles: [...initialUser.roles],
        }
      : {
          fullName: "",
          email: "",
          positionId: initialPositionId ?? null,
          supplierName: null,
          roles: ["USER"],
        },
  );
  const [saving, setSaving] = useState(false);
  const [confirmingMove, setConfirmingMove] = useState(false);
  const [saveError, setSaveError] = useState<Exclude<SaveUserResult["status"], "success"> | null>(
    null,
  );
  const selectedPosition =
    positionsState.status === "loaded"
      ? (positionsState.positions.find((position) => position.id === draft.positionId) ?? null)
      : null;
  const selectedAvailable =
    selectedPosition !== null &&
    (selectedPosition.fullName === null || selectedPosition.id === initialUser?.positionId);
  const canSave = !saving && draft.positionId !== null && selectedAvailable;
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

  async function performSave(): Promise<void> {
    if (!canSave || draft.positionId === null) return;
    setSaving(true);
    setSaveError(null);
    setConfirmingMove(false);
    try {
      const saved = await onSubmit({ ...draft, positionId: draft.positionId });
      if (!mounted.current) return;
      if (saved === "success") onClose();
      else setSaveError(saved);
    } catch {
      if (mounted.current) setSaveError("failure");
    } finally {
      if (mounted.current) setSaving(false);
    }
  }

  function save(event: FormEvent<HTMLFormElement>): void {
    event.preventDefault();
    if (!canSave) return;
    if (mode === "edit" && draft.positionId !== initialUser.positionId) {
      setConfirmingMove(true);
      return;
    }
    void performSave();
  }

  return (
    <>
      <Dialog aria-labelledby="user-dialog-title" fullWidth maxWidth="md" onClose={close} open>
        <DialogTitle id="user-dialog-title">
          {mode === "create" ? "Create user" : "Edit user"}
        </DialogTitle>
        <Box component="form" onSubmit={save}>
          <DialogContent>
            <Stack spacing={2.5} sx={{ pt: 1 }}>
              {saveError !== null && (
                <Alert severity="error">
                  {saveError === "position-occupied"
                    ? "That position has just been filled. Choose another vacant position."
                    : saveError === "administrator-required"
                      ? ADMINISTRATOR_REQUIRED_MESSAGE
                      : saveError === "self-admin-change-not-allowed"
                        ? SELF_ADMIN_CHANGE_NOT_ALLOWED_MESSAGE
                        : "We couldn’t save this user. Please try again."}
                </Alert>
              )}
              <TextField
                autoFocus
                disabled={saving}
                fullWidth
                label="Name"
                required
                onChange={(event) =>
                  setDraft((current) => ({ ...current, fullName: event.target.value }))
                }
                value={draft.fullName}
              />
              <TextField
                disabled={saving || mode === "edit"}
                fullWidth
                label="Email"
                required
                type="email"
                onChange={
                  mode === "create"
                    ? (event) => setDraft((current) => ({ ...current, email: event.target.value }))
                    : undefined
                }
                value={draft.email}
              />
              <TextField
                disabled={saving}
                fullWidth
                label="Supplier name"
                onChange={(event) =>
                  setDraft((current) => ({ ...current, supplierName: event.target.value }))
                }
                slotProps={{ htmlInput: { maxLength: 200 } }}
                value={draft.supplierName ?? ""}
              />
              <PositionPicker
                currentPositionId={mode === "edit" ? initialUser.positionId : null}
                disabled={saving}
                label="Position"
                mode="assignment"
                onPositionIdChange={(positionId) =>
                  setDraft((current) => ({ ...current, positionId }))
                }
                positionId={draft.positionId}
                positionsState={positionsState}
                required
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
              {mode === "edit" && profileRequest && (
                <AdminPersonProfile personId={initialUser.id} request={profileRequest} />
              )}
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
      <Dialog aria-labelledby="move-user-title" open={confirmingMove}>
        <DialogTitle id="move-user-title">Move user to vacant position?</DialogTitle>
        <DialogContent>
          <DialogContentText>
            The user’s current position will become vacant. Its reporting relationships will stay in
            place.
          </DialogContentText>
        </DialogContent>
        <DialogActions>
          <Button onClick={() => setConfirmingMove(false)}>Cancel</Button>
          <Button onClick={() => void performSave()} variant="contained">
            Confirm move
          </Button>
        </DialogActions>
      </Dialog>
    </>
  );
}
