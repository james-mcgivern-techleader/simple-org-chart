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

function EmptyAdminActions(): ReactElement {
  return (
    <Paper
      elevation={0}
      sx={{ border: "1px solid", borderColor: "divider", borderRadius: 3, p: 2.5 }}
    >
      <Typography component="h2" variant="h6">
        Add your first people
      </Typography>
      <Typography color="text.secondary" sx={{ mt: 0.75 }}>
        Import a list or create a position and fill it to start building the organisation view.
      </Typography>
      <Stack direction={{ xs: "column", sm: "row" }} spacing={1.25} sx={{ mt: 2 }}>
        <Button component={RouterLink} to="/organisation-data/csv" variant="contained">
          Import people
        </Button>
        <Button component={RouterLink} to="/positions" variant="outlined">
          Create a position
        </Button>
      </Stack>
    </Paper>
  );
}

// eslint-disable-next-line complexity -- legacy complexity debt
export function HomeRoute(): ReactElement {
  const { session } = useSession();
  const { state, retry } = useOrganisationHealth();
  const isAdmin = session.authenticated && session.user.roles.includes("ADMIN");
  const firstName = session.authenticated ? session.user.fullName.trim().split(/\s+/)[0] : "";

  return (
    <Stack spacing={{ xs: 3.5, md: 4.5 }}>
      <Box>
        <Typography
          color="primary.main"
          sx={{
            fontSize: { xs: "1.15rem", sm: "1.35rem" },
            fontWeight: 800,
            letterSpacing: "0.1em",
            textTransform: "uppercase",
          }}
        >
          Welcome back, {firstName}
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
          {isAdmin &&
            state.health.overview.totalPeople === 0 &&
            state.health.overview.totalPositions === 0 && <EmptyAdminActions />}
          <OrganisationOverview overview={state.health.overview} />
        </Stack>
      )}
    </Stack>
  );
}

export default HomeRoute;
