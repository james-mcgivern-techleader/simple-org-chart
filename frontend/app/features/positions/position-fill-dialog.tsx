import {
  Alert,
  Button,
  Dialog,
  DialogActions,
  DialogContent,
  DialogContentText,
  DialogTitle,
  Stack,
} from "@mui/material";
import { useEffect, useRef, useState } from "react";
import { useSession } from "../../auth/session-context";
import type { UserSearchOption } from "../users/model";
import { UserSearchAutocomplete } from "../users/user-search-autocomplete";
import type { PositionOption } from "./model";
type Props = {
  position: PositionOption;
  onAssign: (userId: string) => Promise<boolean>;
  onCreatePerson: () => void;
  onClose: () => void;
};
export function PositionFillDialog({
  position,
  onAssign,
  onCreatePerson,
  onClose,
}: Props) {
  const { request } = useSession();
  const [person, setPerson] = useState<UserSearchOption | null>(null);
  const [confirming, setConfirming] = useState(false);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState(false);
  const mounted = useRef(true);
  const pending = useRef(false);
  useEffect(() => {
    mounted.current = true;
    return () => {
      mounted.current = false;
    };
  }, []);
  function close() {
    if (!pending.current) onClose();
  }
  async function assign() {
    if (pending.current || !person) return;
    pending.current = true;
    setSaving(true);
    setConfirming(false);
    setError(false);
    try {
      const success = await onAssign(person.id);
      if (!mounted.current) return;
      if (success) onClose();
      else setError(true);
    } catch {
      if (mounted.current) setError(true);
    } finally {
      pending.current = false;
      if (mounted.current) setSaving(false);
    }
  }
  return (
    <>
      <Dialog
        open
        onClose={close}
        fullWidth
        maxWidth="sm"
        aria-labelledby="fill-position-title"
      >
        <DialogTitle id="fill-position-title">
          Fill {position.jobRoleName}
        </DialogTitle>
        <DialogContent>
          <Stack spacing={2} sx={{ pt: 1 }}>
            {error && (
              <Alert severity="error">
                We couldn’t assign this person. The position may have been
                filled. Please try again.
              </Alert>
            )}
            <UserSearchAutocomplete
              disabled={saving}
              request={request}
              value={person}
              onChange={setPerson}
            />
            <Button disabled={saving} onClick={onCreatePerson}>
              Create a person
            </Button>
          </Stack>
        </DialogContent>
        <DialogActions>
          <Button disabled={saving} onClick={close}>
            Cancel
          </Button>
          <Button
            disabled={saving || person === null}
            variant="contained"
            onClick={() => {
              if (person?.positionId) setConfirming(true);
              else void assign();
            }}
          >
            {saving ? "Assigning…" : "Assign person"}
          </Button>
        </DialogActions>
      </Dialog>
      <Dialog
        open={confirming}
        onClose={() => setConfirming(false)}
        aria-labelledby="move-person-title"
      >
        <DialogTitle id="move-person-title">
          Move person to vacant position?
        </DialogTitle>
        <DialogContent>
          <DialogContentText>
            The person’s current position will become vacant. Its reporting
            relationships will stay in place.
          </DialogContentText>
        </DialogContent>
        <DialogActions>
          <Button onClick={() => setConfirming(false)}>Cancel</Button>
          <Button variant="contained" onClick={() => void assign()}>
            Confirm move
          </Button>
        </DialogActions>
      </Dialog>
    </>
  );
}
