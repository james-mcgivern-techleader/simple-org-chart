import { Alert, Paper, Stack, Typography } from "@mui/material";
import type { ReactElement } from "react";

export function AccessDenied(): ReactElement {
  return (
    <Paper
      elevation={0}
      sx={{
        maxWidth: 700,
        p: { xs: 3, sm: 5 },
        border: "1px solid",
        borderColor: "rgba(49, 87, 213, 0.14)",
      }}
    >
      <Stack spacing={2}>
        <Typography component="h1" variant="h3" sx={{ fontWeight: 750, letterSpacing: "-0.035em" }}>
          Access denied
        </Typography>
        <Alert severity="warning">You do not have permission to perform that action.</Alert>
        <Typography color="text.secondary">
          Your session is still active. You can continue using the areas available to you.
        </Typography>
      </Stack>
    </Paper>
  );
}
