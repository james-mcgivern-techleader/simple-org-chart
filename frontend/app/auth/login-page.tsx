import { Alert, Box, Button, Paper, Stack, Typography } from "@mui/material";
import type { ReactElement } from "react";

export function LoginPage({
  loginError = false,
  unavailable = false,
}: {
  loginError?: boolean;
  unavailable?: boolean;
}): ReactElement {
  return (
    <Box sx={{ display: "grid", minHeight: "60vh", placeItems: "center" }}>
      <Paper
        elevation={0}
        sx={{
          width: "100%",
          maxWidth: 560,
          p: { xs: 3, sm: 5 },
          border: "1px solid",
          borderColor: "rgba(49, 87, 213, 0.14)",
          boxShadow: "0 28px 80px rgba(23, 33, 59, 0.10)",
        }}
      >
        <Stack spacing={3}>
          <Typography
            component="h1"
            variant="h2"
            sx={{ fontWeight: 750, letterSpacing: "-0.04em" }}
          >
            Welcome to Simple Org Chart
          </Typography>
          <Typography color="text.secondary" sx={{ fontSize: "1.08rem", lineHeight: 1.65 }}>
            Sign in to view your organisation and its reporting structure.
          </Typography>
          {loginError && (
            <Alert severity="error">We could not sign you in. Please try again.</Alert>
          )}
          {unavailable && (
            <Alert severity="warning">
              The application session is unavailable. Please try again.
            </Alert>
          )}
          <Button
            component="a"
            href="/oauth2/authorization/simple-org-chart"
            size="large"
            variant="contained"
          >
            Log in
          </Button>
        </Stack>
      </Paper>
    </Box>
  );
}
