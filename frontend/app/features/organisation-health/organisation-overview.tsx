import { Box, Paper, Stack, Typography } from "@mui/material";
import type { ReactElement } from "react";
import { Link as RouterLink } from "react-router";

import type { OrganisationHealthOverview } from "./model";

function SummaryMetric({ label, value }: { label: string; value: string | number }): ReactElement {
  return (
    <Paper
      elevation={0}
      sx={{ border: "1px solid", borderColor: "divider", borderRadius: 3, p: { xs: 2.25, sm: 3 } }}
    >
      <Typography
        component="span"
        sx={{
          display: "block",
          fontSize: { xs: "2rem", sm: "2.5rem" },
          fontWeight: 800,
          letterSpacing: "-0.04em",
          lineHeight: 1,
        }}
      >
        {value}
      </Typography>
      <Typography color="text.secondary" sx={{ mt: 1 }}>
        {label}
      </Typography>
    </Paper>
  );
}

function StructureMetric({
  label,
  value,
}: {
  label: string;
  value: string | number;
}): ReactElement {
  return (
    <Box>
      <Typography color="text.secondary" sx={{ fontSize: "0.82rem", fontWeight: 700 }}>
        {label}
      </Typography>
      <Typography
        component="span"
        sx={{ display: "block", fontSize: "1.55rem", fontWeight: 800, mt: 0.5 }}
      >
        {value}
      </Typography>
    </Box>
  );
}

// eslint-disable-next-line max-lines-per-function -- legacy complexity debt
export function OrganisationOverview({
  overview,
}: {
  overview: OrganisationHealthOverview;
}): ReactElement {
  const largestTeam = Math.max(1, ...overview.teamSizes.map((team) => team.memberCount));

  return (
    <Stack spacing={{ xs: 3, md: 4 }}>
      {overview.totalPeople === 0 && overview.totalPositions === 0 && (
        <Paper
          elevation={0}
          sx={{
            bgcolor: "rgba(49, 87, 213, 0.06)",
            border: "1px solid",
            borderColor: "rgba(49, 87, 213, 0.15)",
            borderRadius: 3,
            p: { xs: 2.5, sm: 3 },
          }}
        >
          <Typography component="h2" variant="h6">
            Your organisation is ready to grow
          </Typography>
          <Typography color="text.secondary" sx={{ mt: 0.75 }}>
            Organisation data will appear here as people and positions are added.
          </Typography>
        </Paper>
      )}

      <Box
        data-overview-grid
        sx={{
          display: "grid",
          gap: 2,
          gridTemplateColumns: { xs: "1fr", sm: "repeat(3, minmax(0, 1fr))" },
        }}
      >
        <SummaryMetric label="Total positions" value={overview.totalPositions} />
        <SummaryMetric label="Occupied positions" value={overview.occupiedPositions} />
        <SummaryMetric label="Vacant positions" value={overview.vacantPositions} />
        <SummaryMetric label="Vacancy rate" value={`${overview.vacancyRate}%`} />
        <SummaryMetric label="People" value={overview.totalPeople} />
        <SummaryMetric label="Teams" value={overview.totalTeams} />
        <SummaryMetric label="Contractors" value={overview.contractorCount} />
      </Box>

      <Box
        aria-labelledby="team-sizes-title"
        component="section"
        sx={{
          bgcolor: "background.paper",
          border: "1px solid",
          borderColor: "divider",
          borderRadius: 3,
          p: { xs: 2.25, sm: 3 },
        }}
      >
        <Typography component="h2" id="team-sizes-title" variant="h6">
          Team sizes
        </Typography>
        {overview.teamSizes.length === 0 ? (
          <Typography color="text.secondary" sx={{ mt: 1.5 }}>
            No teams have been added yet.
          </Typography>
        ) : (
          <Stack component="ul" spacing={1.5} sx={{ listStyle: "none", m: 0, mt: 2.5, p: 0 }}>
            {overview.teamSizes.map((team) => {
              const relativeWidth =
                team.memberCount === 0 ? 0 : Math.max(8, (team.memberCount / largestTeam) * 100);
              return (
                <Box component="li" key={team.teamId}>
                  <Box
                    aria-label={`${team.teamName}, ${team.memberCount} people, colour ${team.colour}`}
                    component={RouterLink}
                    to={`/org-chart?teamId=${encodeURIComponent(team.teamId)}`}
                    sx={{
                      color: "text.primary",
                      display: "block",
                      textDecoration: "none",
                      "&:focus-visible": {
                        borderRadius: 1,
                        outline: "3px solid",
                        outlineColor: "primary.main",
                        outlineOffset: 3,
                      },
                    }}
                  >
                    <Stack
                      direction="row"
                      spacing={2}
                      sx={{ alignItems: "baseline", justifyContent: "space-between" }}
                    >
                      <Typography component="span" sx={{ fontWeight: 750 }}>
                        {team.teamName}
                      </Typography>
                      <Typography
                        component="span"
                        color="text.secondary"
                        sx={{ flexShrink: 0, fontSize: "0.78rem", fontWeight: 750 }}
                      >
                        {team.memberCount} people
                      </Typography>
                    </Stack>
                    <Box
                      data-testid="team-size-bar"
                      sx={{
                        bgcolor: "rgba(95, 107, 133, 0.12)",
                        borderRadius: 999,
                        mt: 0.75,
                        minHeight: "0.55rem",
                        overflow: "hidden",
                        position: "relative",
                      }}
                    >
                      <Box
                        aria-hidden="true"
                        sx={{
                          bgcolor: team.colour,
                          borderRadius: 999,
                          inset: 0,
                          position: "absolute",
                          width: `${relativeWidth}%`,
                        }}
                      />
                    </Box>
                    <Typography
                      component="span"
                      color="text.secondary"
                      sx={{ display: "block", fontSize: "0.72rem", mt: 0.5 }}
                    >
                      Colour {team.colour}
                    </Typography>
                  </Box>
                </Box>
              );
            })}
          </Stack>
        )}
      </Box>

      <Box
        aria-labelledby="structure-title"
        component="section"
        sx={{
          bgcolor: "background.paper",
          border: "1px solid",
          borderColor: "divider",
          borderRadius: 3,
          p: { xs: 2.25, sm: 3 },
        }}
      >
        <Typography component="h2" id="structure-title" variant="h6">
          Organisation structure
        </Typography>
        <Typography color="text.secondary" sx={{ mt: 1 }}>
          Includes occupied and vacant positions. Span counts direct-report positions; depth counts
          reporting links from a root. Averages and vacancy percentage are rounded to one decimal.
        </Typography>
        <Box
          sx={{
            display: "grid",
            gap: { xs: 2.5, md: 3 },
            gridTemplateColumns: {
              xs: "repeat(2, minmax(0, 1fr))",
              md: "repeat(5, minmax(0, 1fr))",
            },
            mt: 2.5,
          }}
        >
          <StructureMetric label="Management positions" value={overview.structure.managerCount} />
          <StructureMetric
            label="Average position manager span"
            value={overview.structure.averageManagerSpan}
          />
          <StructureMetric
            label="Maximum position manager span"
            value={overview.structure.maximumManagerSpan}
          />
          <StructureMetric
            label="Average position reporting depth"
            value={overview.structure.averageReportingDepth}
          />
          <StructureMetric
            label="Maximum position reporting depth"
            value={overview.structure.maximumReportingDepth}
          />
        </Box>
      </Box>
    </Stack>
  );
}
