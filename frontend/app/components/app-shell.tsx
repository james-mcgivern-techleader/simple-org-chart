import {
  AppBar,
  Box,
  Button,
  Chip,
  Container,
  Menu,
  MenuItem,
  Stack,
  Toolbar,
  Typography,
} from "@mui/material";
import { useState, type MouseEvent, type ReactElement, type ReactNode } from "react";
import { Link as RouterLink, useInRouterContext, useLocation } from "react-router";

import { getApplicationConfig } from "../application-config";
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
  { label: "Directory", to: "/directory" },
  { label: "People", to: "/users", administratorOnly: true },
  { label: "Positions", to: "/positions", administratorOnly: true },
  { label: "Teams", to: "/teams", administratorOnly: true },
  { label: "Job roles", to: "/job-roles", administratorOnly: true },
  { label: "Data", to: "/organisation-data", administratorOnly: true },
  { label: "History", to: "/history", administratorOnly: true },
];

function isCurrentView(pathname: string, item: NavigationItem): boolean {
  return (
    pathname === item.to ||
    pathname.startsWith(`${item.to}/`) ||
    item.activePaths?.includes(pathname) === true
  );
}

function Brand({
  linked,
  title,
  iconUrl,
}: {
  linked: boolean;
  title: string;
  iconUrl: string;
}): ReactElement {
  const markUrl = iconUrl.trim().length > 0 ? iconUrl : "/brand-mark.svg";
  const contents = (
    <>
      <Box
        alt=""
        component="img"
        src={markUrl}
        sx={{ height: 28, objectFit: "contain", width: 28 }}
      />
      <Typography
        component="div"
        sx={{
          whiteSpace: "nowrap",
          "@container app-shell (max-width: 72rem)": { display: "none" },
        }}
        variant="h6"
      >
        {title}
      </Typography>
    </>
  );
  const sharedStyles = {
    alignItems: "center",
    color: "inherit",
    flexShrink: 0,
    textDecoration: "none",
  };
  return linked ? (
    <Stack
      aria-label={title}
      component={RouterLink}
      direction="row"
      spacing={1.5}
      sx={sharedStyles}
      to="/"
    >
      {contents}
    </Stack>
  ) : (
    <Stack direction="row" spacing={1.5} sx={sharedStyles}>
      {contents}
    </Stack>
  );
}

function PrimaryNavigation({ user }: { user: AuthenticatedSession["user"] }): ReactElement {
  const { pathname } = useLocation();
  const isAdministrator = user.roles.includes("ADMIN");

  return (
    <Box
      aria-label="Primary"
      component="nav"
      sx={{
        display: "flex",
        flex: "1 1 auto",
        gap: 0.75,
        minWidth: 0,
        overflowX: "auto",
        whiteSpace: "nowrap",
      }}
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

function AccountMenu({
  user,
  csrf,
  linked,
}: {
  user: AuthenticatedSession["user"];
  csrf: CsrfState;
  linked: boolean;
}): ReactElement {
  const [anchorElement, setAnchorElement] = useState<HTMLElement | null>(null);
  const open = anchorElement !== null;

  function openMenu(event: MouseEvent<HTMLButtonElement>): void {
    setAnchorElement(event.currentTarget);
  }

  function closeMenu(): void {
    setAnchorElement(null);
  }

  return (
    <Stack direction="row" spacing={1} sx={{ alignItems: "center", flex: "0 0 auto" }}>
      {user.roles
        .filter((role) => role !== "USER")
        .map((role) => (
          <Chip
            key={role}
            label={role}
            size="small"
            sx={{ bgcolor: "rgba(255,255,255,0.13)", color: "common.white" }}
          />
        ))}
      <Button
        aria-controls={open ? "app-shell-account-menu" : undefined}
        aria-expanded={open ? "true" : undefined}
        aria-haspopup="menu"
        color="inherit"
        id="app-shell-account-button"
        onClick={openMenu}
        size="small"
        sx={{ fontWeight: 700, whiteSpace: "nowrap" }}
      >
        {user.fullName}
        <Box
          aria-hidden="true"
          component="span"
          sx={{ fontSize: "0.8em", lineHeight: 1, ml: 0.75 }}
        >
          ▾
        </Box>
      </Button>
      <Box
        component="form"
        action="/logout"
        id="app-shell-logout"
        method="post"
        sx={{ display: "none" }}
      >
        <input name={csrf.parameterName} type="hidden" value={csrf.token} />
      </Box>
      <Menu
        anchorEl={anchorElement}
        id="app-shell-account-menu"
        onClose={closeMenu}
        open={open}
        slotProps={{ list: { "aria-labelledby": "app-shell-account-button" } }}
      >
        {linked ? (
          <MenuItem component={RouterLink} onClick={closeMenu} to="/profile">
            Profile
          </MenuItem>
        ) : (
          <MenuItem component="a" href="/profile" onClick={closeMenu}>
            Profile
          </MenuItem>
        )}
        <MenuItem component="button" form="app-shell-logout" onClick={closeMenu} type="submit">
          Log out
        </MenuItem>
      </Menu>
    </Stack>
  );
}

export function AppShell({ children, user, csrf }: AppShellProps): ReactElement {
  const inRouterContext = useInRouterContext();
  const { branding } = getApplicationConfig();

  return (
    <Box sx={{ minHeight: "100vh", bgcolor: "background.default" }}>
      <AppBar component="header" color="secondary" elevation={0} position="static">
        <Toolbar
          sx={{
            containerName: "app-shell",
            containerType: "inline-size",
            flexWrap: "nowrap",
            gap: { xs: 1, sm: 2 },
            minHeight: { xs: 60, sm: 68 },
            px: { xs: 2, sm: 3 },
          }}
        >
          <Brand iconUrl={branding.iconUrl} linked={inRouterContext} title={branding.title} />
          {user && inRouterContext && <PrimaryNavigation user={user} />}
          {user && csrf && <AccountMenu csrf={csrf} linked={inRouterContext} user={user} />}
        </Toolbar>
      </AppBar>
      <Box component="main">
        <Container maxWidth="lg" sx={{ py: { xs: 6, md: 11 } }}>
          {children}
        </Container>
      </Box>
    </Box>
  );
}
