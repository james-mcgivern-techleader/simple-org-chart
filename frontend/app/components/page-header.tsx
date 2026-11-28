import { Box, Link as MuiLink, Stack, Typography } from "@mui/material";
import type { ReactElement, ReactNode } from "react";
import { Link as RouterLink } from "react-router";

type PageHeaderProps = {
  title: string;
  description: string;
  primaryAction?: ReactNode;
  backLabel?: string;
  backTo?: string;
};

export function PageHeader({
  title,
  description,
  primaryAction,
  backLabel = "Back to home",
  backTo = "/",
}: PageHeaderProps): ReactElement {
  return (
    <Stack spacing={1.5}>
      <MuiLink
        component={RouterLink}
        to={backTo}
        underline="hover"
        sx={{ alignSelf: "flex-start", fontWeight: 700 }}
      >
        {backLabel}
      </MuiLink>
      <Stack
        direction={{ xs: "column", sm: "row" }}
        spacing={2}
        sx={{ alignItems: { sm: "center" }, justifyContent: "space-between" }}
      >
        <Box>
          <Typography
            component="h1"
            variant="h2"
            sx={{ fontWeight: 750, letterSpacing: "-0.035em" }}
          >
            {title}
          </Typography>
          <Typography color="text.secondary" sx={{ fontSize: "1.08rem", mt: 1.5 }}>
            {description}
          </Typography>
        </Box>
        {primaryAction}
      </Stack>
    </Stack>
  );
}
