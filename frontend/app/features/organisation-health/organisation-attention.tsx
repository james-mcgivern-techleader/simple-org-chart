import { Accordion, AccordionDetails, AccordionSummary, Box, Paper, Stack, SvgIcon, Typography } from "@mui/material";
import type { ReactElement, ReactNode } from "react";
import { Link as RouterLink } from "react-router";

import type { OrganisationHealthAttention } from "./model";

const linkSx = {
  borderRadius: 1.5,
  color: "primary.main",
  display: "block",
  fontWeight: 750,
  p: 1,
  textDecoration: "none",
  "&:hover": { bgcolor: "rgba(49, 87, 213, 0.07)" },
  "&:focus-visible": { outline: "3px solid", outlineColor: "primary.main", outlineOffset: 2 },
} as const;

function FindingCard({ children, description, title }: {
  children: ReactNode;
  description: string;
  title: string;
}): ReactElement {
  return (
    <Paper
      component="article"
      elevation={0}
      sx={{ bgcolor: "#fff8d6", border: "1px solid", borderColor: "rgba(156, 107, 0, 0.28)", borderRadius: 2.5, p: 2.25 }}
    >
      <SvgIcon
        aria-hidden="true"
        data-testid="attention-warning-icon"
        sx={{ color: "#8a5a00", display: "block", fontSize: "1.4rem", mb: 1.25 }}
      >
        <path d="M1 21h22L12 2 1 21zm12-3h-2v2h2v-2zm0-2h-2v-5h2v5z" />
      </SvgIcon>
      <Typography component="h2" variant="h6" sx={{ fontSize: "1rem" }}>{title}</Typography>
      <Typography color="text.secondary" sx={{ fontSize: "0.9rem", mt: 0.75 }}>{description}</Typography>
      <Stack spacing={0.25} sx={{ mt: 1.25 }}>{children}</Stack>
    </Paper>
  );
}

function plural(count: number, singular: string, pluralValue = `${singular}s`): string {
  return count === 1 ? singular : pluralValue;
}

export function OrganisationAttention({ attention }: {
  attention: OrganisationHealthAttention;
}): ReactElement {
  const categoryCounts = [
    attention.additionalRootCount,
    attention.peopleWithoutTeams.length,
    attention.incompleteProfiles.length,
    attention.onePersonTeams.length,
    attention.similarJobRoles.length,
    attention.wideManagerSpans.length,
  ];
  const activeCategoryCount = categoryCounts.filter((count) => count > 0).length;
  const healthySignals = [
    attention.additionalRootCount === 0 ? "One or fewer top-level people" : null,
    attention.peopleWithoutTeams.length === 0 ? "Everyone belongs to a team" : null,
    attention.incompleteProfiles.length === 0 ? "Everyone has a job role" : null,
    attention.onePersonTeams.length === 0 ? "No one-person teams" : null,
    attention.similarJobRoles.length === 0 ? "Job-role names look distinct" : null,
    attention.wideManagerSpans.length === 0 ? "Manager spans are within the current guideline" : null,
  ].filter((signal): signal is string => signal !== null);

  return (
    <Stack spacing={2.5}>
      <Box aria-label="Needs attention" component="section">
        {activeCategoryCount > 0 && (
          <Box sx={{ display: "grid", gap: 1.5, gridTemplateColumns: { xs: "1fr", md: "repeat(2, minmax(0, 1fr))" } }}>
            {attention.additionalRootCount > 0 && (
              <FindingCard
                description={`${attention.additionalRootCount} additional ${plural(attention.additionalRootCount, "root")} may need review. Candidates: ${attention.rootCandidates.map((person) => person.fullName).join(", ")}.`}
                title="Additional organisation roots"
              >
                <Box component={RouterLink} sx={linkSx} to="/org-chart">
                  Review organisation roots in org chart
                </Box>
              </FindingCard>
            )}
            {attention.peopleWithoutTeams.length > 0 && (
              <FindingCard
                description={`${attention.peopleWithoutTeams.length} ${plural(attention.peopleWithoutTeams.length, "person", "people")} may be missing a team.`}
                title="People without teams"
              >
                <Box component={RouterLink} sx={linkSx} to="/users?healthFilter=without-team">
                  Review {attention.peopleWithoutTeams.length} {plural(attention.peopleWithoutTeams.length, "person", "people")} without teams
                </Box>
              </FindingCard>
            )}
            {attention.incompleteProfiles.length > 0 && (
              <FindingCard
                description={`${attention.incompleteProfiles.length} ${plural(attention.incompleteProfiles.length, "profile")} may be missing a job role.`}
                title="Incomplete profiles"
              >
                <Box component={RouterLink} sx={linkSx} to="/users?healthFilter=incomplete-profile">
                  Review {attention.incompleteProfiles.length} incomplete {plural(attention.incompleteProfiles.length, "profile")}
                </Box>
              </FindingCard>
            )}
            {attention.onePersonTeams.length > 0 && (
              <FindingCard
                description={`${attention.onePersonTeams.length} ${plural(attention.onePersonTeams.length, "team")} currently has one member.`}
                title="One-person teams"
              >
                {attention.onePersonTeams.map((team) => (
                  <Box
                    component={RouterLink}
                    key={team.teamId}
                    sx={linkSx}
                    to={`/org-chart?teamId=${encodeURIComponent(team.teamId)}`}
                  >
                    View {team.teamName} team in org chart
                  </Box>
                ))}
              </FindingCard>
            )}
            {attention.similarJobRoles.length > 0 && (
              <FindingCard
                description={`${attention.similarJobRoles.length} ${plural(attention.similarJobRoles.length, "role pair")} may be a naming typo.`}
                title="Suspiciously similar job roles"
              >
                {attention.similarJobRoles.map((pair) => (
                  <Box
                    component={RouterLink}
                    key={`${pair.firstRoleId}:${pair.secondRoleId}`}
                    sx={linkSx}
                    to="/job-roles"
                  >
                    Review {pair.firstRoleName} and {pair.secondRoleName} job roles
                  </Box>
                ))}
              </FindingCard>
            )}
            {attention.wideManagerSpans.length > 0 && (
              <FindingCard
                description={`${attention.wideManagerSpans.length} ${plural(attention.wideManagerSpans.length, "manager")} has more than 10 direct reports.`}
                title="Wide manager spans"
              >
                {attention.wideManagerSpans.map((manager) => (
                  <Box
                    component={RouterLink}
                    key={manager.userId}
                    sx={linkSx}
                    to={`/org-chart?userId=${encodeURIComponent(manager.userId)}`}
                  >
                    View {manager.fullName} in org chart
                  </Box>
                ))}
              </FindingCard>
            )}
          </Box>
        )}
      </Box>

      {healthySignals.length > 0 && (
        <Accordion
          aria-label="Healthy signals"
          component="section"
          disableGutters
          elevation={0}
          slots={{ heading: "div" }}
          sx={{ bgcolor: "rgba(24, 128, 92, 0.06)", border: "1px solid", borderColor: "rgba(24, 128, 92, 0.18)",
            borderRadius: 2.5, overflow: "hidden", "&::before": { display: "none" } }}
        >
          <AccordionSummary
            expandIcon={(
              <SvgIcon aria-hidden="true" sx={{ fontSize: "1.25rem" }}>
                <path d="M7.41 8.59 12 13.17l4.59-4.58L18 10l-6 6-6-6 1.41-1.41z" />
              </SvgIcon>
            )}
            sx={{ px: 2.25, "& .MuiAccordionSummary-content": { my: 1.75 } }}
          >
            <Typography component="h2" variant="h6" sx={{ fontSize: "1rem" }}>Healthy signals</Typography>
          </AccordionSummary>
          <AccordionDetails sx={{ px: 2.25, pb: 2.25, pt: 0 }}>
            <Typography color="text.secondary">{healthySignals.join(" · ")}</Typography>
          </AccordionDetails>
        </Accordion>
      )}
    </Stack>
  );
}
