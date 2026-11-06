import { Box, Stack, Typography } from "@mui/material";
import type { ReactElement } from "react";

import { useSession } from "../auth/session-context";
import {
  HealthDashboardError,
  HealthDashboardSkeleton,
} from "../features/organisation-health/dashboard-state";
import { OrganisationOverview } from "../features/organisation-health/organisation-overview";
import { useOrganisationHealth } from "../features/organisation-health/use-organisation-health";

export function HomeRoute(): ReactElement {
  const { session } = useSession();
  const { state, retry } = useOrganisationHealth();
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
      {state.status === "loaded" && <OrganisationOverview overview={state.health.overview} />}
    </Stack>
  );
}

export default HomeRoute;
