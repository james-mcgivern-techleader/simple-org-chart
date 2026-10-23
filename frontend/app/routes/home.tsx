import { Box, Stack, Typography } from "@mui/material";
import type { ReactElement } from "react";
import { Link as RouterLink } from "react-router";

import { useSession } from "../auth/session-context";

const adminDestinations = [
  { label: "Manage people", to: "/users", icon: "♙" },
  { label: "Manage teams", to: "/teams", icon: "▦" },
  { label: "Manage job roles", to: "/job-roles", icon: "◇" },
];

export function HomeRoute(): ReactElement {
  const { session } = useSession();
  const isAdmin = session.authenticated && session.user.roles.includes("ADMIN");
  const firstName = session.authenticated
    ? session.user.fullName.trim().split(/\s+/)[0]
    : "";

  return (
    <Stack spacing={{ xs: 4, md: 5 }}>
      <Box>
        <Typography
          color="primary.main"
          sx={{
            fontSize: "0.78rem",
            fontWeight: 800,
            letterSpacing: "0.14em",
            textTransform: "uppercase",
          }}
        >
          Welcome back, {firstName}
        </Typography>
        <Typography component="h1" variant="h1" sx={{ mt: 1.5, maxWidth: 760 }}>
          What would you like to do?
        </Typography>
        <Typography
          color="text.secondary"
          sx={{ fontSize: { xs: "1.05rem", sm: "1.18rem" }, lineHeight: 1.65, mt: 2, maxWidth: 680 }}
        >
          See your organisation at a glance, update your details, or keep its people and structure up to date.
        </Typography>
      </Box>

      <Box sx={{ display: "grid", gridTemplateColumns: { xs: "1fr", sm: "repeat(2, minmax(0, 1fr))" }, gap: 2 }}>
        <Box
          component={RouterLink}
          to="/org-chart"
          aria-label="View org chart"
          sx={{
            display: "flex",
            minHeight: { xs: 150, sm: 184 },
            flexDirection: "column",
            justifyContent: "space-between",
            p: { xs: 2.5, sm: 3 },
            borderRadius: 3,
            color: "common.white",
            bgcolor: "primary.main",
            boxShadow: "0 18px 42px rgba(49, 87, 213, 0.24)",
            textDecoration: "none",
            transition: "transform 160ms ease, box-shadow 160ms ease",
            "&:hover": {
              transform: "translateY(-3px)",
              boxShadow: "0 22px 48px rgba(49, 87, 213, 0.30)",
            },
            "&:focus-visible": {
              outline: "3px solid",
              outlineColor: "secondary.main",
              outlineOffset: 3,
            },
          }}
        >
          <Box
            aria-hidden="true"
            sx={{ display: "grid", placeItems: "center", width: 46, height: 46, borderRadius: 2, bgcolor: "rgba(255,255,255,0.16)", fontSize: "1.35rem" }}
          >
            ↗
          </Box>
          <Box>
            <Typography component="span" sx={{ display: "block", fontSize: "1.2rem", fontWeight: 800 }}>
              View org chart
            </Typography>
            <Typography component="span" sx={{ display: "block", mt: 0.5, color: "rgba(255,255,255,0.76)" }}>
              Explore people and reporting lines
            </Typography>
          </Box>
        </Box>

        <Box
          component={RouterLink}
          to="/profile"
          aria-label="Edit my profile"
          sx={{
            display: "flex",
            minHeight: { xs: 150, sm: 184 },
            flexDirection: "column",
            justifyContent: "space-between",
            p: { xs: 2.5, sm: 3 },
            border: "1px solid",
            borderColor: "rgba(49, 87, 213, 0.16)",
            borderRadius: 3,
            color: "text.primary",
            bgcolor: "background.paper",
            boxShadow: "0 12px 32px rgba(23, 33, 59, 0.07)",
            textDecoration: "none",
            transition: "transform 160ms ease, box-shadow 160ms ease, border-color 160ms ease",
            "&:hover": {
              transform: "translateY(-3px)",
              borderColor: "primary.main",
              boxShadow: "0 18px 38px rgba(23, 33, 59, 0.11)",
            },
            "&:focus-visible": {
              outline: "3px solid",
              outlineColor: "primary.main",
              outlineOffset: 3,
            },
          }}
        >
          <Box
            aria-hidden="true"
            sx={{ display: "grid", placeItems: "center", width: 46, height: 46, borderRadius: 2, color: "primary.main", bgcolor: "rgba(49, 87, 213, 0.10)", fontSize: "1.35rem" }}
          >
            ◎
          </Box>
          <Box>
            <Typography component="span" sx={{ display: "block", fontSize: "1.2rem", fontWeight: 800 }}>
              Edit my profile
            </Typography>
            <Typography component="span" color="text.secondary" sx={{ display: "block", mt: 0.5 }}>
              Update your name and email address
            </Typography>
          </Box>
        </Box>
      </Box>

      {isAdmin && (
        <Box>
          <Typography
            sx={{ mb: 1.5, color: "text.secondary", fontSize: "0.72rem", fontWeight: 800, letterSpacing: "0.12em", textTransform: "uppercase" }}
          >
            Administration
          </Typography>
          <Box sx={{ display: "grid", gridTemplateColumns: { xs: "1fr", sm: "repeat(3, minmax(0, 1fr))" }, gap: 2 }}>
            {adminDestinations.map((destination) => (
              <Box
                key={destination.to}
                component={RouterLink}
                to={destination.to}
                aria-label={destination.label}
                sx={{
                  display: "flex",
                  minHeight: 116,
                  flexDirection: "column",
                  justifyContent: "space-between",
                  p: 2.25,
                  border: "1px solid",
                  borderColor: "divider",
                  borderRadius: 2.5,
                  color: "text.primary",
                  bgcolor: "background.paper",
                  textDecoration: "none",
                  transition: "transform 160ms ease, border-color 160ms ease, box-shadow 160ms ease",
                  "&:hover": {
                    transform: "translateY(-2px)",
                    borderColor: "primary.main",
                    boxShadow: "0 12px 28px rgba(23, 33, 59, 0.08)",
                  },
                  "&:focus-visible": {
                    outline: "3px solid",
                    outlineColor: "primary.main",
                    outlineOffset: 3,
                  },
                }}
              >
                <Typography aria-hidden="true" component="span" color="primary.main" sx={{ fontSize: "1.15rem" }}>
                  {destination.icon}
                </Typography>
                <Typography component="span" sx={{ fontWeight: 800 }}>
                  {destination.label}
                </Typography>
              </Box>
            ))}
          </Box>
        </Box>
      )}
    </Stack>
  );
}

export default HomeRoute;
