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
  FormControlLabel,
  IconButton,
  MenuItem,
  Stack,
  TextField,
  Typography,
} from "@mui/material";
import { useRef, useState, type FormEvent, type ReactElement } from "react";

import type { ProfileFieldDefinitionResponse } from "../../api/generated/types.gen";
import type { DefinitionDeleteResult, DefinitionSaveResult } from "./api";
import {
  customFieldTypes,
  newDefinitionDraft,
  toDefinitionDraft,
  toDefinitionRequest,
  validateDefinitionDraft,
  type DefinitionDraft,
} from "./model";

type Props = {
  activeCustomDefinitions: number;
  definition?: ProfileFieldDefinitionResponse;
  initialDraft?: DefinitionDraft;
  onClose: () => void;
  onDelete: (definition: ProfileFieldDefinitionResponse) => Promise<DefinitionDeleteResult> | void;
  onSave: (input: ReturnType<typeof toDefinitionRequest>) => Promise<DefinitionSaveResult>;
};

function confirmationTitle(
  definition: ProfileFieldDefinitionResponse | undefined,
  draft: DefinitionDraft,
): string {
  if (definition?.userHideable && !draft.userHideable) return "Make this field always visible?";
  return "Deactivate this field?";
}

// eslint-disable-next-line complexity, max-lines-per-function -- one editor coordinates server locks, option lifecycle, and two explicit confirmations
export function ProfileFieldDialog({
  activeCustomDefinitions,
  definition,
  initialDraft,
  onClose,
  onDelete,
  onSave,
}: Props): ReactElement {
  const creating = definition === undefined;
  const [draft, setDraft] = useState<DefinitionDraft>(() =>
    definition
      ? toDefinitionDraft(definition)
      : (initialDraft ?? newDefinitionDraft("SHORT_TEXT", activeCustomDefinitions)),
  );
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [confirming, setConfirming] = useState(false);
  const [confirmingDelete, setConfirmingDelete] = useState(false);
  const mutationInFlight = useRef(false);
  const errors = validateDefinitionDraft(draft, {
    activeCustomDefinitions,
    originalActive: definition?.active ?? null,
  });
  const select = draft.type === "SINGLE_SELECT" || draft.type === "MULTI_SELECT";
  const consequential =
    definition !== undefined &&
    ((definition.userHideable && !draft.userHideable) || (definition.active && !draft.active));

  function update<K extends keyof DefinitionDraft>(key: K, value: DefinitionDraft[K]): void {
    if (mutationInFlight.current) return;
    setDraft((current) => ({ ...current, [key]: value }));
    setError(null);
  }

  async function persist(confirm: boolean): Promise<void> {
    if (mutationInFlight.current || errors.length > 0) return;
    mutationInFlight.current = true;
    setSaving(true);
    const result = await onSave(toDefinitionRequest(draft, confirm));
    mutationInFlight.current = false;
    setSaving(false);
    setConfirming(false);
    if (result.status === "success") {
      onClose();
      return;
    }
    setError(
      result.status === "stale"
        ? "This field changed by someone else. Close and reopen it before trying again."
        : result.status === "confirmation-required"
          ? "Confirm the visibility consequence before saving."
          : result.status === "conflict"
            ? "This field conflicts with an existing field or a configured limit."
            : "We couldn’t save this field. Please try again.",
    );
  }

  function submit(event: FormEvent): void {
    event.preventDefault();
    if (mutationInFlight.current) return;
    if (consequential) setConfirming(true);
    else void persist(false);
  }

  async function remove(): Promise<void> {
    if (!definition || mutationInFlight.current) return;
    mutationInFlight.current = true;
    setSaving(true);
    const result = await onDelete(definition);
    mutationInFlight.current = false;
    setSaving(false);
    setConfirmingDelete(false);
    if (result === undefined || result === "deleted") {
      onClose();
      return;
    }
    setError(
      result === "conflict"
        ? "This field is in use. Deactivate it instead to preserve historical values."
        : result === "stale"
          ? "This field changed by someone else. Close and reopen it before trying again."
          : "We couldn’t delete this field. Please try again.",
    );
  }

  return (
    <>
      <Dialog
        aria-labelledby="profile-field-dialog-title"
        fullWidth
        maxWidth="md"
        open
        onClose={saving ? undefined : onClose}
      >
        <DialogTitle id="profile-field-dialog-title">
          {creating ? "Create directory field" : `Edit ${definition.label}`}
        </DialogTitle>
        <Box component="form" onSubmit={submit}>
          <DialogContent>
            <Stack spacing={2.25} sx={{ pt: 1 }}>
              {error && <Alert severity="error">{error}</Alert>}
              <TextField
                disabled={saving || definition?.keyLocked}
                label="Stable key"
                required
                value={draft.stableKey}
                onChange={(event) => update("stableKey", event.target.value)}
              />
              <TextField
                disabled={saving || definition?.typeLocked}
                label="Field type"
                select
                value={draft.type ?? "SYSTEM"}
                onChange={(event) => update("type", event.target.value as DefinitionDraft["type"])}
              >
                {definition?.origin === "SYSTEM" && (
                  <MenuItem value="SYSTEM">System field</MenuItem>
                )}
                {customFieldTypes.map((type) => (
                  <MenuItem key={type} value={type}>
                    {type.replaceAll("_", " ")}
                  </MenuItem>
                ))}
              </TextField>
              <TextField
                disabled={saving || definition?.origin === "SYSTEM"}
                label="Label"
                required
                value={draft.label}
                onChange={(event) => update("label", event.target.value)}
              />
              <TextField
                disabled={saving || definition?.origin === "SYSTEM"}
                label="Help text"
                multiline
                minRows={2}
                value={draft.helpText}
                onChange={(event) => update("helpText", event.target.value)}
              />
              <TextField
                disabled={saving || definition?.origin === "SYSTEM"}
                label="Section"
                required
                value={draft.displaySection}
                onChange={(event) => update("displaySection", event.target.value)}
              />
              <TextField
                disabled={saving || definition?.origin === "SYSTEM"}
                label="Display order"
                type="number"
                value={draft.displayOrder}
                onChange={(event) => update("displayOrder", Number(event.target.value))}
              />
              <FormControlLabel
                control={
                  <Checkbox
                    checked={draft.active}
                    disabled={saving || creating || definition?.origin === "SYSTEM"}
                    onChange={(event) => update("active", event.target.checked)}
                  />
                }
                label="Active"
              />
              <FormControlLabel
                control={
                  <Checkbox
                    checked={draft.userHideable}
                    disabled={saving || definition?.hideabilityLocked}
                    onChange={(event) => update("userHideable", event.target.checked)}
                  />
                }
                label="Users can hide this field"
              />
              {select && (
                <Stack
                  component="fieldset"
                  spacing={1.5}
                  sx={{ border: "1px solid", borderColor: "divider", p: 2 }}
                >
                  <Typography component="legend" sx={{ fontWeight: 700 }}>
                    Options
                  </Typography>
                  {draft.options.map((option, index) => (
                    <Stack direction="row" key={option.id ?? `new-${index}`} spacing={1}>
                      <TextField
                        disabled={saving}
                        fullWidth
                        label={`Option ${index + 1}`}
                        value={option.label}
                        onChange={(event) =>
                          setDraft((current) => ({
                            ...current,
                            options: current.options.map((value, optionIndex) =>
                              optionIndex === index
                                ? { ...value, label: event.target.value }
                                : value,
                            ),
                          }))
                        }
                      />
                      <FormControlLabel
                        control={
                          <Checkbox
                            checked={option.active}
                            disabled={saving}
                            onChange={(event) =>
                              setDraft((current) => ({
                                ...current,
                                options: current.options.map((value, optionIndex) =>
                                  optionIndex === index
                                    ? { ...value, active: event.target.checked }
                                    : value,
                                ),
                              }))
                            }
                          />
                        }
                        label="Active"
                      />
                      <IconButton
                        aria-label={`Remove option ${index + 1}`}
                        disabled={saving}
                        onClick={() =>
                          update(
                            "options",
                            draft.options.filter((_, optionIndex) => optionIndex !== index),
                          )
                        }
                      >
                        ×
                      </IconButton>
                    </Stack>
                  ))}
                  <Button
                    disabled={
                      saving || draft.options.filter((option) => option.active).length >= 100
                    }
                    onClick={() =>
                      update("options", [
                        ...draft.options,
                        { id: null, label: "", displayOrder: draft.options.length, active: true },
                      ])
                    }
                  >
                    Add option
                  </Button>
                </Stack>
              )}
              {errors.length > 0 && <Alert severity="warning">{errors.join(". ")}</Alert>}
            </Stack>
          </DialogContent>
          <DialogActions>
            {definition && !definition.deletionLocked && (
              <Button
                color="error"
                disabled={saving}
                onClick={() => setConfirmingDelete(true)}
                sx={{ mr: "auto" }}
              >
                Delete field
              </Button>
            )}
            <Button disabled={saving} onClick={onClose}>
              Cancel
            </Button>
            <Button disabled={saving || errors.length > 0} type="submit" variant="contained">
              {creating ? "Create field" : "Save field"}
            </Button>
          </DialogActions>
        </Box>
      </Dialog>
      <Dialog aria-labelledby="field-consequence-title" open={confirming}>
        <DialogTitle id="field-consequence-title">
          {confirmationTitle(definition, draft)}
        </DialogTitle>
        <DialogContent>
          <DialogContentText>
            Existing hidden values may become visible in the employee directory, and deactivated
            values remain available to administrators as history.
          </DialogContentText>
        </DialogContent>
        <DialogActions>
          <Button disabled={saving} onClick={() => setConfirming(false)}>
            Cancel
          </Button>
          <Button disabled={saving} onClick={() => void persist(true)} variant="contained">
            Confirm visibility change
          </Button>
        </DialogActions>
      </Dialog>
      <Dialog aria-labelledby="delete-field-title" open={confirmingDelete}>
        <DialogTitle id="delete-field-title">Delete field?</DialogTitle>
        <DialogContent>
          <DialogContentText>
            Unused custom fields can be deleted. Fields with stored values must be deactivated
            instead.
          </DialogContentText>
        </DialogContent>
        <DialogActions>
          <Button disabled={saving} onClick={() => setConfirmingDelete(false)}>
            Cancel
          </Button>
          <Button color="error" disabled={saving} onClick={() => void remove()}>
            Delete field
          </Button>
        </DialogActions>
      </Dialog>
    </>
  );
}
