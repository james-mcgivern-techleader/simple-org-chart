import { Box, Stack, Typography } from "@mui/material";
import type { ReactElement } from "react";

export type OrganisationImportStep =
  "upload" | "colours" | "catalogues" | "people" | "positions" | "confirm" | "summary";

const labels: Record<OrganisationImportStep, string> = {
  upload: "Upload",
  colours: "Resolve team colours",
  catalogues: "Review catalogues",
  people: "Review people",
  positions: "Review positions",
  confirm: "Confirm",
  summary: "Summary",
};

export function OrganisationImportStepper({
  currentStep,
  includeCatalogues = true,
  includeConfirm = true,
  includeColours = true,
}: {
  currentStep: OrganisationImportStep;
  includeCatalogues?: boolean;
  includeConfirm?: boolean;
  includeColours?: boolean;
}): ReactElement {
  const steps = (Object.keys(labels) as OrganisationImportStep[]).filter(
    (step) =>
      (step !== "colours" || includeColours) &&
      (step !== "catalogues" || includeCatalogues) &&
      (step !== "confirm" || includeConfirm),
  );
  const currentIndex = steps.indexOf(currentStep);
  return (
    <Box aria-label="Organisation import progress" component="nav">
      <Stack
        component="ol"
        direction={{ xs: "column", sm: "row" }}
        spacing={1}
        sx={{ listStyle: "none", m: 0, p: 0 }}
      >
        {steps.map((step, index) => (
          <Box
            aria-current={index === currentIndex ? "step" : undefined}
            component="li"
            key={step}
            sx={{
              border: "1px solid",
              borderColor: index === currentIndex ? "primary.main" : "divider",
              borderRadius: 1,
              px: 1.5,
              py: 1,
            }}
          >
            <Typography component="span" sx={{ fontWeight: 700 }}>
              {labels[step]}
            </Typography>
            <Typography
              color="text.secondary"
              component="span"
              sx={{ display: "block", fontSize: "0.75rem" }}
            >
              {index < currentIndex ? "Completed" : index === currentIndex ? "Current" : "Upcoming"}
            </Typography>
          </Box>
        ))}
      </Stack>
    </Box>
  );
}
