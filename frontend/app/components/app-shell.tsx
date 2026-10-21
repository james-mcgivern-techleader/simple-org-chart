import { AppBar, Box, Button, Chip, Container, Stack, Toolbar, Typography } from "@mui/material";
import type { ReactElement, ReactNode } from "react";

import type { CsrfState, AuthenticatedSession } from "../auth/session";

type AppShellProps = {
  children: ReactNode;
  user?: AuthenticatedSession["user"];
  csrf?: CsrfState | null;
};

export function AppShell({ children, user, csrf }: AppShellProps): ReactElement {
  return (
    <Box sx={{ minHeight: "100vh", bgcolor: "background.default" }}>
      <AppBar component="header" color="secondary" elevation={0} position="static">
        <Container maxWidth="lg">
          <Toolbar disableGutters sx={{ minHeight: { xs: 60, sm: 68 }, justifyContent: "space-between", gap: 2 }}>
            <Stack direction="row" spacing={1.5} sx={{ alignItems: "center" }}>
              <Box
                aria-hidden="true"
                sx={{
                  width: 12,
                  height: 12,
                  borderRadius: "3px",
                  bgcolor: "primary.main",
                  boxShadow: "10px 0 0 rgba(255,255,255,0.28)",
                }}
              />
              <Typography component="div" variant="h6">
                Simple Org Chart
              </Typography>
              <Chip
                label="Foundation"
                size="small"
                sx={{
                  color: "rgba(255,255,255,0.82)",
                  bgcolor: "rgba(255,255,255,0.1)",
                  border: "1px solid rgba(255,255,255,0.15)",
                  fontWeight: 650,
                }}
              />
            </Stack>
            {user && csrf && (
              <Stack direction="row" spacing={1} sx={{ alignItems: "center", flexWrap: "wrap", justifyContent: "flex-end" }}>
                <Typography component="span" sx={{ fontWeight: 700 }}>
                  {user.fullName}
                </Typography>
                <Button color="inherit" href="/profile" size="small">
                  Profile
                </Button>
                {user.roles.map((role) => (
                  <Chip key={role} label={role} size="small" sx={{ bgcolor: "rgba(255,255,255,0.13)", color: "common.white" }} />
                ))}
                <Box component="form" action="/logout" method="post">
                  <input name={csrf.parameterName} type="hidden" value={csrf.token} />
                  <Button color="inherit" size="small" type="submit" variant="outlined">
                    Log out
                  </Button>
                </Box>
              </Stack>
            )}
          </Toolbar>
        </Container>
      </AppBar>
      <Box component="main">
        <Container maxWidth="lg" sx={{ py: { xs: 6, md: 11 } }}>
          {children}
        </Container>
      </Box>
    </Box>
  );
}
