import { Box, Button, Paper, Stack, Typography } from "@mui/material";
import type { ReactElement } from "react";
import { Link as RouterLink } from "react-router";

import { useSession } from "../auth/session-context";
import {
  HealthDashboardError,
  HealthDashboardSkeleton,
} from "../features/organisation-health/dashboard-state";
import { OrganisationOverview } from "../features/organisation-health/organisation-overview";
import { OrganisationAttention } from "../features/organisation-health/organisation-attention";
import { useOrganisationHealth } from "../features/organisation-health/use-organisation-health";

const administrationDestinations = [
  { label: "Manage people", to: "/users" },
  { label: "Manage teams", to: "/teams" },
  { label: "Manage job roles", to: "/job-roles" },
  { label: "Organisation data", to: "/organisation-data" },
];

function AdministrationLinks(): ReactElement {
  return (
    <Box aria-label="Administration" component="section">
      <Typography component="h2" sx={{ color: "text.secondary", fontSize: "0.75rem", fontWeight: 800,
        letterSpacing: "0.12em", textTransform: "uppercase" }}>
        Administration
      </Typography>
      <Stack direction={{ xs: "column", sm: "row" }} spacing={1.25} sx={{ mt: 1.25 }}>
        {administrationDestinations.map((destination) => (
          <Button component={RouterLink} key={destination.to} to={destination.to} variant="text">
            {destination.label}
          </Button>
        ))}
      </Stack>
    </Box>
  );
}

function EmptyAdminActions(): ReactElement {
  return (
    <Paper elevation={0} sx={{ border: "1px solid", borderColor: "divider", borderRadius: 3, p: 2.5 }}>
      <Typography component="h2" variant="h6">Add your first people</Typography>
      <Typography color="text.secondary" sx={{ mt: 0.75 }}>
        Import a list or create people one at a time to start building the organisation view.
      </Typography>
      <Stack direction={{ xs: "column", sm: "row" }} spacing={1.25} sx={{ mt: 2 }}>
        <Button component={RouterLink} to="/users/import" variant="contained">Import people</Button>
        <Button component={RouterLink} to="/users" variant="outlined">Create a person</Button>
      </Stack>
    </Paper>
  );
}

export function HomeRoute(): ReactElement {
  const { session } = useSession();
  const { state, retry } = useOrganisationHealth();
  const isAdmin = session.authenticated && session.user.roles.includes("ADMIN");
  const firstName = session.authenticated
    ? session.user.fullName.trim().split(/\s+/)[0]
    : "";

  return (
    <Stack spacing={{ xs: 3.5, md: 4.5 }}>
      <Box>
        <Typography
          color="primary.main"
          sx={{ fontSize: "0.78rem", fontWeight: 800, letterSpacing: "0.14em", textTransform: "uppercase" }}
        >
          Welcome back, {firstName}
        </Typography>
        <Typography component="h1" variant="h1" sx={{ fontSize: { xs: "2.5rem", md: "4rem" }, mt: 1.25 }}>
          Organisation health
        </Typography>
        <Typography color="text.secondary" sx={{ fontSize: { xs: "1rem", sm: "1.12rem" }, mt: 1.5, maxWidth: 700 }}>
          A live view of your people, teams, and reporting structure.
        </Typography>
      </Box>

      {state.status === "loading" && <HealthDashboardSkeleton />}
      {state.status === "error" && <HealthDashboardError retry={retry} />}
      {state.status === "loaded" && isAdmin && state.health.attention === undefined && (
        <HealthDashboardError retry={retry} />
      )}
      {state.status === "loaded" && (!isAdmin || state.health.attention !== undefined) && (
        <Stack spacing={{ xs: 3, md: 4 }}>
          {isAdmin && state.health.attention !== undefined && (
            <OrganisationAttention attention={state.health.attention} />
          )}
          {isAdmin && state.health.overview.totalPeople === 0 && <EmptyAdminActions />}
          <OrganisationOverview overview={state.health.overview} />
          {isAdmin && <AdministrationLinks />}
        </Stack>
      )}
    </Stack>
  );
}

export default HomeRoute;
