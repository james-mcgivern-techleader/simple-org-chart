import { Alert, Button, Stack, Typography } from "@mui/material";
import { useEffect, useRef, useState, type ReactElement } from "react";

export type ImportStaleAlertProps = {
  busy: boolean;
  onRegenerate: () => Promise<boolean>;
};

export function ImportStaleAlert({ busy, onRegenerate }: ImportStaleAlertProps): ReactElement {
  const [pending, setPending] = useState(false);
  const [failed, setFailed] = useState(false);
  const mounted = useRef(true);

  useEffect(
    () => () => {
      mounted.current = false;
    },
    [],
  );

  async function regenerate(): Promise<void> {
    if (busy || pending) return;
    setPending(true);
    setFailed(false);
    try {
      const regenerated = await onRegenerate();
      if (mounted.current && !regenerated) setFailed(true);
    } catch {
      if (mounted.current) setFailed(true);
    } finally {
      if (mounted.current) setPending(false);
    }
  }

  return (
    <Stack spacing={2}>
      <Alert severity="warning">
        <Typography component="h2" variant="h6">
          The organisation changed
        </Typography>
        <Typography>
          This preview is stale and cannot be imported. Regenerate it from the retained CSV settings
          to restart review against the current organisation.
        </Typography>
      </Alert>
      {failed && <Alert severity="error">We couldn’t regenerate the preview. Try again.</Alert>}
      <Button
        disabled={busy || pending}
        onClick={() => void regenerate()}
        sx={{ alignSelf: "flex-start" }}
        variant="contained"
      >
        {pending ? "Regenerating preview…" : "Regenerate preview"}
      </Button>
    </Stack>
  );
}
