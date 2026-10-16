import { AppBar, Box, Chip, Container, Stack, Toolbar, Typography } from "@mui/material";
import type { ReactElement, ReactNode } from "react";

export function AppShell({ children }: { children: ReactNode }): ReactElement {
  return (
    <Box sx={{ minHeight: "100vh", bgcolor: "background.default" }}>
      <AppBar component="header" color="secondary" elevation={0} position="static">
        <Container maxWidth="lg">
          <Toolbar disableGutters sx={{ minHeight: { xs: 60, sm: 68 } }}>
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
