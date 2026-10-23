import {
  Alert,
  Box,
  Button,
  Dialog,
  DialogActions,
  DialogContent,
  DialogTitle,
  Stack,
  TextField,
} from "@mui/material";
import { useState, type FormEvent, type ReactElement } from "react";

import { TEAM_COLOUR_INPUT_PATTERN, type TeamInput } from "./model";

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
          <Button disabled={saving} onClick={close}>Cancel</Button>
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
