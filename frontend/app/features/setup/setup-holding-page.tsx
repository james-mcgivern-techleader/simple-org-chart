import { Alert, Button, Paper, Stack, Typography } from "@mui/material";
import { useState, type ReactElement } from "react";

import { useSession } from "../../auth/session-context";

export function SetupHoldingPage(): ReactElement {
  const { refresh, status } = useSession();
  const [refreshing, setRefreshing] = useState(false);

  async function checkAgain(): Promise<void> {
    if (refreshing) return;
    setRefreshing(true);
    try {
      await refresh();
    } finally {
      setRefreshing(false);
    }
  }

  return (
    <Paper
      elevation={0}
      sx={{
        border: "1px solid",
        borderColor: "divider",
        maxWidth: 640,
        mx: "auto",
        p: { xs: 3, sm: 5 },
      }}
    >
      <Stack spacing={2.5}>
        <Typography component="h1" variant="h2">
          Setup in progress
        </Typography>
        <Typography>
          This application is being configured. Please speak to your administrator.
        </Typography>
        {status === "error" && (
          <Alert severity="warning">We couldn’t check the setup status. You can try again.</Alert>
        )}
        <Button
          disabled={refreshing}
          onClick={() => void checkAgain()}
          sx={{ alignSelf: "flex-start" }}
          variant="contained"
        >
          {refreshing ? "Checking…" : "Check again"}
        </Button>
      </Stack>
    </Paper>
  );
}
