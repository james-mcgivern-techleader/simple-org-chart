import { Alert, Button } from "@mui/material";
import type { ReactElement } from "react";

export function AccessDenied({ onDismiss }: { onDismiss: () => void }): ReactElement {
  return (
    <Alert
      action={(
        <Button color="inherit" onClick={onDismiss} size="small">
          Dismiss
        </Button>
      )}
      severity="warning"
      sx={{ mb: 3 }}
    >
      You do not have permission to perform that action. Your session is still active.
    </Alert>
  );
}
