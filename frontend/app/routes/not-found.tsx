import { Link as MuiLink, Stack, Typography } from "@mui/material";
import type { ReactElement } from "react";
import { Link as RouterLink } from "react-router";

export function NotFoundRoute(): ReactElement {
  return (
    <Stack spacing={2.5} sx={{ maxWidth: 640, py: { xs: 2, md: 5 } }}>
      <Typography
        color="primary.main"
        sx={{
          fontSize: "0.78rem",
          fontWeight: 800,
          letterSpacing: "0.14em",
          textTransform: "uppercase",
        }}
      >
        Unknown destination
      </Typography>
      <Typography component="h1" variant="h2" sx={{ fontWeight: 750, letterSpacing: "-0.035em" }}>
        Page not found
      </Typography>
      <Typography color="text.secondary" sx={{ fontSize: "1.12rem", lineHeight: 1.65 }}>
        The page you’re looking for doesn’t exist or has moved.
      </Typography>
      <MuiLink
        component={RouterLink}
        to="/"
        underline="always"
        sx={{ alignSelf: "flex-start", fontWeight: 750, textUnderlineOffset: 4 }}
      >
        Return home
      </MuiLink>
    </Stack>
  );
}

export default NotFoundRoute;
