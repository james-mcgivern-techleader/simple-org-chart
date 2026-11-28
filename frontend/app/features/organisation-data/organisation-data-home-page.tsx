import { Box, Paper, Stack, Typography } from "@mui/material";
import type { ReactElement } from "react";
import { Link as RouterLink } from "react-router";

import { PageHeader } from "../../components/page-header";

const choiceStyles = {
  border: "1px solid",
  borderColor: "divider",
  color: "text.primary",
  display: "flex",
  minHeight: "14rem",
  p: { xs: 3, sm: 4 },
  textDecoration: "none",
  transition: "border-color 160ms ease, box-shadow 160ms ease, transform 160ms ease",
  "&:hover": {
    borderColor: "primary.main",
    boxShadow: "0 16px 38px rgba(23, 33, 59, 0.10)",
    transform: "translateY(-2px)",
  },
  "&:focus-visible": {
    outline: "3px solid",
    outlineColor: "primary.main",
    outlineOffset: 3,
  },
};

export function OrganisationDataHomePage(): ReactElement {
  return (
    <Stack spacing={3.5}>
      <PageHeader
        title="Data"
        description="Import people from a spreadsheet, or move complete organisation data using JSON."
      />
      <Box
        sx={{
          display: "grid",
          gap: 2.5,
          gridTemplateColumns: { xs: "1fr", md: "repeat(2, minmax(0, 1fr))" },
        }}
      >
        <Paper component={RouterLink} elevation={0} sx={choiceStyles} to="/organisation-data/csv">
          <Stack spacing={1.5} sx={{ justifyContent: "space-between" }}>
            <Box>
              <Typography
                color="primary.main"
                sx={{
                  fontSize: "0.78rem",
                  fontWeight: 800,
                  letterSpacing: "0.12em",
                  textTransform: "uppercase",
                }}
              >
                CSV
              </Typography>
              <Typography component="h2" sx={{ fontSize: "1.65rem", fontWeight: 800, mt: 1 }}>
                Import people from CSV
              </Typography>
              <Typography color="text.secondary" sx={{ mt: 1.25 }}>
                Upload a spreadsheet of people, review field mappings, and safely add or update
                users.
              </Typography>
            </Box>
            <Typography color="primary.main" sx={{ fontWeight: 800 }}>
              Open CSV import →
            </Typography>
          </Stack>
        </Paper>
        <Paper component={RouterLink} elevation={0} sx={choiceStyles} to="/organisation-data/json">
          <Stack spacing={1.5} sx={{ justifyContent: "space-between" }}>
            <Box>
              <Typography
                color="primary.main"
                sx={{
                  fontSize: "0.78rem",
                  fontWeight: 800,
                  letterSpacing: "0.12em",
                  textTransform: "uppercase",
                }}
              >
                JSON
              </Typography>
              <Typography component="h2" sx={{ fontSize: "1.65rem", fontWeight: 800, mt: 1 }}>
                Import or export JSON
              </Typography>
              <Typography color="text.secondary" sx={{ mt: 1.25 }}>
                Download or merge portable teams, job roles, and people as one organisation
                document.
              </Typography>
            </Box>
            <Typography color="primary.main" sx={{ fontWeight: 800 }}>
              Open JSON tools →
            </Typography>
          </Stack>
        </Paper>
      </Box>
    </Stack>
  );
}
