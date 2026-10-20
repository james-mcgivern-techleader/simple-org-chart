import { Box, Button, Paper, Stack, Typography } from "@mui/material";
import type { ReactElement } from "react";
import { Link as RouterLink } from "react-router";

import { useSession } from "../auth/session-context";

const concepts = [
  { label: "People", detail: "The individuals who make work happen" },
  { label: "Teams", detail: "The groups that create shared momentum" },
  { label: "Structure", detail: "The reporting lines that connect them" },
];

export function HomeRoute(): ReactElement {
  const { session } = useSession();
  const isAdmin = session.authenticated && session.user.roles.includes("ADMIN");

  return (
    <Box
      sx={{
        display: "grid",
        gridTemplateColumns: { xs: "1fr", md: "minmax(0, 1.05fr) minmax(360px, 0.95fr)" },
        gap: { xs: 6, md: 10 },
        alignItems: "center",
      }}
    >
      <Stack spacing={3}>
        <Typography
          color="primary.main"
          sx={{ fontSize: "0.78rem", fontWeight: 800, letterSpacing: "0.14em", textTransform: "uppercase" }}
        >
          Organisation clarity
        </Typography>
        <Typography component="h1" variant="h1" sx={{ maxWidth: 660 }}>
          See the shape of your team
        </Typography>
        <Typography color="text.secondary" sx={{ fontSize: { xs: "1.08rem", sm: "1.25rem" }, lineHeight: 1.65, maxWidth: 590 }}>
          A practical home for people, reporting lines, and teams.
        </Typography>
        <Stack direction="row" spacing={1.5} sx={{ alignSelf: "flex-start", flexWrap: "wrap" }}>
          <Button component={RouterLink} to="/org-chart" variant="contained">
            Org Chart
          </Button>
        </Stack>
        {isAdmin && (
          <Stack direction="row" spacing={1.5} sx={{ alignSelf: "flex-start", flexWrap: "wrap" }}>
            <Button component={RouterLink} to="/users" variant="outlined">
              Manage users
            </Button>
            <Button component={RouterLink} to="/teams" variant="outlined">
              Manage teams
            </Button>
            <Button component={RouterLink} to="/job-roles" variant="outlined">
              Manage job roles
            </Button>
          </Stack>
        )}
      </Stack>

      <Paper
        elevation={0}
        sx={{
          position: "relative",
          overflow: "hidden",
          p: { xs: 2.5, sm: 4 },
          border: "1px solid",
          borderColor: "rgba(49, 87, 213, 0.14)",
          boxShadow: "0 28px 80px rgba(23, 33, 59, 0.10)",
          "&::before": {
            content: '""',
            position: "absolute",
            inset: "0 auto 0 0",
            width: 5,
            bgcolor: "primary.main",
          },
        }}
      >
        <Stack spacing={2.25}>
          {concepts.map((concept, index) => (
            <Box
              key={concept.label}
              sx={{
                display: "grid",
                gridTemplateColumns: "42px minmax(0, 1fr)",
                gap: 2,
                alignItems: "center",
                p: 2,
                borderRadius: 2,
                bgcolor: index === 1 ? "rgba(49, 87, 213, 0.08)" : "rgba(246, 248, 252, 0.9)",
              }}
            >
              <Box
                aria-hidden="true"
                sx={{
                  display: "grid",
                  placeItems: "center",
                  width: 42,
                  height: 42,
                  borderRadius: "50%",
                  color: index === 1 ? "common.white" : "primary.main",
                  bgcolor: index === 1 ? "primary.main" : "rgba(49, 87, 213, 0.11)",
                  fontWeight: 800,
                }}
              >
                {index + 1}
              </Box>
              <Box>
                <Typography sx={{ fontWeight: 750 }}>{concept.label}</Typography>
                <Typography color="text.secondary" variant="body2">
                  {concept.detail}
                </Typography>
              </Box>
            </Box>
          ))}
        </Stack>
      </Paper>
    </Box>
  );
}

export default HomeRoute;
