import {
  Alert,
  Box,
  Button,
  Dialog,
  DialogActions,
  DialogContent,
  DialogContentText,
  DialogTitle,
  Stack,
  TextField,
} from "@mui/material";
import { useState, type FormEvent, type ReactElement } from "react";

import type { DeleteTeamResult } from "./api";
import { TEAM_COLOUR_INPUT_PATTERN, type TeamInput, type TeamListItem } from "./model";

export type TeamDialogMode = "create" | "edit";

type TeamDialogProps = {
  initialValue: TeamInput;
  mode: TeamDialogMode;
  onClose: () => void;
  onSubmit: (input: TeamInput) => Promise<boolean>;
  open: boolean;
};

function TeamDialogContent({
  initialValue,
  mode,
  onClose,
  onSubmit,
  open,
}: TeamDialogProps): ReactElement {
  const [draftName, setDraftName] = useState(initialValue.name);
  const [draftColour, setDraftColour] = useState(initialValue.colour);
  const [selectedColour, setSelectedColour] = useState(initialValue.colour.toLowerCase());
  const [saving, setSaving] = useState(false);
  const [saveError, setSaveError] = useState(false);
  const isDraftColourValid = TEAM_COLOUR_INPUT_PATTERN.test(draftColour);

  function close(): void {
    if (!saving) {
      onClose();
    }
  }

  function updateRawColour(colour: string): void {
    setDraftColour(colour);
    if (TEAM_COLOUR_INPUT_PATTERN.test(colour)) {
      setSelectedColour(colour.toLowerCase());
    }
  }

  function updateSelectedColour(colour: string): void {
    setSelectedColour(colour);
    setDraftColour(colour);
  }

  async function submit(event: FormEvent<HTMLFormElement>): Promise<void> {
    event.preventDefault();
    if (!isDraftColourValid || saving) {
      return;
    }
    setSaving(true);
    setSaveError(false);
    try {
      if (await onSubmit({ name: draftName, colour: draftColour })) {
        onClose();
      } else {
        setSaveError(true);
      }
    } catch {
      setSaveError(true);
    } finally {
      setSaving(false);
    }
  }

  return (
    <Dialog aria-labelledby="team-dialog-title" fullWidth maxWidth="sm" onClose={close} open={open}>
      <DialogTitle id="team-dialog-title">
        {mode === "create" ? "Create team" : "Edit team"}
      </DialogTitle>
      <Box component="form" onSubmit={(event) => void submit(event)}>
        <DialogContent>
          <Stack spacing={2.5} sx={{ pt: 1 }}>
            {saveError && (
              <Alert severity="error">We couldn’t save this team. Please try again.</Alert>
            )}
            <TextField
              autoFocus
              disabled={saving}
              fullWidth
              label="Name"
              onChange={(event) => setDraftName(event.target.value)}
              required
              value={draftName}
            />
            <Stack direction={{ xs: "column", sm: "row" }} spacing={2}>
              <TextField
                disabled={saving}
                label="Colour picker"
                onChange={(event) => updateSelectedColour(event.target.value)}
                required
                slotProps={{ htmlInput: { "aria-label": "Colour picker" } }}
                sx={{ width: { sm: 140 } }}
                type="color"
                value={selectedColour}
              />
              <TextField
                disabled={saving}
                error={!isDraftColourValid}
                fullWidth
                helperText={!isDraftColourValid ? "Enter a colour in #RRGGBB format." : " "}
                label="Hex colour"
                onChange={(event) => updateRawColour(event.target.value)}
                required
                value={draftColour}
              />
            </Stack>
          </Stack>
        </DialogContent>
        <DialogActions sx={{ px: 3, pb: 2.5 }}>
          <Button disabled={saving} onClick={close}>
            Cancel
          </Button>
          <Button disabled={saving || !isDraftColourValid} type="submit" variant="contained">
            {saving ? "Saving…" : mode === "create" ? "Create" : "Save changes"}
          </Button>
        </DialogActions>
      </Box>
    </Dialog>
  );
}

export function TeamDialog(props: TeamDialogProps): ReactElement {
  const draftKey = props.open
    ? `${props.mode}:${props.initialValue.name}:${props.initialValue.colour}`
    : "closed";

  return <TeamDialogContent key={draftKey} {...props} />;
}

type TeamDeleteDialogProps = {
  team: TeamListItem | null;
  onClose: () => void;
  onDelete: (id: string) => Promise<DeleteTeamResult>;
};

type DeleteError = "in-use" | "generic" | null;

function TeamDeleteDialogContent({ team, onClose, onDelete }: TeamDeleteDialogProps): ReactElement {
  const [deleting, setDeleting] = useState(false);
  const [deleteError, setDeleteError] = useState<DeleteError>(null);

  function close(): void {
    if (!deleting) {
      onClose();
    }
  }

  async function confirmDelete(): Promise<void> {
    if (!team || deleting) {
      return;
    }
    setDeleting(true);
    setDeleteError(null);
    try {
      const result = await onDelete(team.id);
      if (result === "deleted") {
        onClose();
      } else {
        setDeleteError(result === "in-use" ? "in-use" : "generic");
      }
    } catch {
      setDeleteError("generic");
    } finally {
      setDeleting(false);
    }
  }

  return (
    <Dialog aria-labelledby="delete-team-title" onClose={close} open={team !== null}>
      <DialogTitle id="delete-team-title">Delete team</DialogTitle>
      <DialogContent>
        <Stack spacing={2}>
          <DialogContentText>Delete {team?.name}? This action cannot be undone.</DialogContentText>
          {deleteError === "in-use" && (
            <Alert severity="error">Reassign users from this team before deleting it.</Alert>
          )}
          {deleteError === "generic" && (
            <Alert severity="error">We couldn’t delete this team. Please try again.</Alert>
          )}
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button disabled={deleting} onClick={close}>
          Cancel
        </Button>
        <Button
          color="error"
          disabled={deleting}
          onClick={() => void confirmDelete()}
          variant="contained"
        >
          {deleting ? "Deleting…" : "Delete"}
        </Button>
      </DialogActions>
    </Dialog>
  );
}

export function TeamDeleteDialog(props: TeamDeleteDialogProps): ReactElement {
  const targetKey = props.team?.id ?? "closed";
  return <TeamDeleteDialogContent key={targetKey} {...props} />;
}
