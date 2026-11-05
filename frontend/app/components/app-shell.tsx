import { AppBar, Box, Button, Chip, Container, Stack, Toolbar, Typography } from "@mui/material";
import type { ReactElement, ReactNode } from "react";
import { Link as RouterLink, useInRouterContext, useLocation } from "react-router";

import type { CsrfState, AuthenticatedSession } from "../auth/session";

type AppShellProps = {
  children: ReactNode;
  user?: AuthenticatedSession["user"];
  csrf?: CsrfState | null;
};

type NavigationItem = {
  label: string;
  to: string;
  activePaths?: string[];
  administratorOnly?: boolean;
};

const navigationItems: NavigationItem[] = [
  { label: "Home", to: "/" },
  { label: "Org chart", to: "/org-chart", activePaths: ["/full-org-chart"] },
  { label: "People", to: "/users", administratorOnly: true },
  { label: "Teams", to: "/teams", administratorOnly: true },
  { label: "Job roles", to: "/job-roles", administratorOnly: true },
  { label: "Profile", to: "/profile" },
];

function isCurrentView(pathname: string, item: NavigationItem): boolean {
  return pathname === item.to
    || pathname.startsWith(`${item.to}/`)
    || item.activePaths?.includes(pathname) === true;
}

function Brand({ linked }: { linked: boolean }): ReactElement {
  const contents = <>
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
  </>;
  const sharedStyles = { alignItems: "center", color: "inherit", textDecoration: "none" };
  return linked
    ? <Stack component={RouterLink} direction="row" spacing={1.5} sx={sharedStyles} to="/">{contents}</Stack>
    : <Stack direction="row" spacing={1.5} sx={sharedStyles}>{contents}</Stack>;
}

function PrimaryNavigation({ user }: { user: AuthenticatedSession["user"] }): ReactElement {
  const { pathname } = useLocation();
  const isAdministrator = user.roles.includes("ADMIN");

  return (
    <Box
      aria-label="Primary"
      component="nav"
      sx={{ display: "flex", gap: 0.75, overflowX: "auto", pb: 1.25 }}
    >
      {navigationItems
        .filter((item) => !item.administratorOnly || isAdministrator)
        .map((item) => {
          const current = isCurrentView(pathname, item);
          return (
            <Button
              aria-current={current ? "page" : undefined}
              color="inherit"
              component={RouterLink}
              key={item.to}
              size="small"
              sx={{
                bgcolor: current ? "primary.main" : "transparent",
                color: "common.white",
                flex: "0 0 auto",
                fontWeight: current ? 800 : 650,
                px: 1.5,
                "&:hover": {
                  bgcolor: current ? "primary.dark" : "rgba(255,255,255,0.12)",
                },
              }}
              to={item.to}
            >
              {item.label}
            </Button>
          );
        })}
    </Box>
  );
}

export function AppShell({ children, user, csrf }: AppShellProps): ReactElement {
  const inRouterContext = useInRouterContext();

  return (
    <Box sx={{ minHeight: "100vh", bgcolor: "background.default" }}>
      <AppBar component="header" color="secondary" elevation={0} position="static">
        <Container maxWidth="lg">
          <Toolbar disableGutters sx={{ minHeight: { xs: 60, sm: 68 }, justifyContent: "space-between", gap: 2 }}>
            <Brand linked={inRouterContext} />
            {user && csrf && (
              <Stack direction="row" spacing={1} sx={{ alignItems: "center", flexWrap: "wrap", justifyContent: "flex-end" }}>
                <Typography component="span" sx={{ fontWeight: 700 }}>
                  {user.fullName}
                </Typography>
                {user.roles.filter((role) => role !== "USER").map((role) => (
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
          {user && inRouterContext && <PrimaryNavigation user={user} />}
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
