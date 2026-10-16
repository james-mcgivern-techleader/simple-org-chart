import { Paper, Stack, Typography } from "@mui/material";
import type { ReactElement } from "react";

export function RootError({ error }: { error: unknown }): ReactElement {
  void error;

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
          Something went wrong
        </Typography>
        <Typography color="text.secondary" sx={{ fontSize: "1.08rem" }}>
          The application could not display this page.
        </Typography>
      </Stack>
    </Paper>
  );
}
