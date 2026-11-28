import { Box, Stack, Typography } from "@mui/material";
import type { ReactElement } from "react";

import type { UserImportReviewStep } from "./import-review-steps";

export type UserImportWizardStep = "upload" | "map" | UserImportReviewStep | "summary";

export type ImportStepperProps = {
  currentStep: UserImportWizardStep;
  includeTeams: boolean;
  includeJobRoles: boolean;
  confirmAvailable: boolean;
};

const labels: Record<UserImportWizardStep, string> = {
  upload: "Upload",
  map: "Map",
  teams: "Teams",
  jobRoles: "Job roles",
  users: "Users",
  confirm: "Confirm",
  summary: "Summary",
};

export function ImportStepper({
  currentStep,
  includeTeams,
  includeJobRoles,
  confirmAvailable,
}: ImportStepperProps): ReactElement {
  const steps: UserImportWizardStep[] = ["upload", "map"];
  if (includeTeams) steps.push("teams");
  if (includeJobRoles) steps.push("jobRoles");
  steps.push("users", "confirm", "summary");
  const currentIndex = steps.indexOf(currentStep);

  return (
    <Box aria-label="Import progress" component="nav">
      <Stack
        component="ol"
        direction={{ xs: "column", sm: "row" }}
        spacing={1}
        sx={{ listStyle: "none", m: 0, p: 0 }}
      >
        {steps.map((step, index) => {
          const unavailable = !confirmAvailable && step === "confirm";
          const state = unavailable
            ? "Unavailable"
            : index < currentIndex
              ? "Completed"
              : index === currentIndex
                ? "Current"
                : "Upcoming";
          return (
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
                {state}
              </Typography>
            </Box>
          );
        })}
      </Stack>
    </Box>
  );
}
