import { Alert, Button, Stack, Typography } from "@mui/material";
import { useEffect, useRef, useState, type ReactElement } from "react";

export type OrganisationImportStaleAlertProps = {
  busy: boolean;
  onRegenerate: () => Promise<boolean>;
};

export function OrganisationImportStaleAlert({
  busy,
  onRegenerate,
}: OrganisationImportStaleAlertProps): ReactElement {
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
      const result = await onRegenerate();
      if (mounted.current && !result) setFailed(true);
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
          This comparison is stale and cannot be imported. Regenerate it from the retained JSON
          against the current organisation.
        </Typography>
      </Alert>
      {failed && (
        <Alert aria-label="Regeneration failed" severity="error">
          We couldn’t regenerate the comparison. Try again.
        </Alert>
      )}
      <Button
        disabled={busy || pending}
        onClick={() => void regenerate()}
        sx={{ alignSelf: "flex-start" }}
        variant="contained"
      >
        {pending ? "Regenerating comparison…" : "Regenerate comparison"}
      </Button>
    </Stack>
  );
}
