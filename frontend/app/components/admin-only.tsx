import { Link as MuiLink, Stack, Typography } from "@mui/material";
import type { ReactElement, ReactNode } from "react";
import { Link as RouterLink } from "react-router";

import { useSession } from "../auth/session-context";

type AdminOnlyProps = {
  resourceName: string;
  children: ReactNode;
};

export function AdminOnly({ resourceName, children }: AdminOnlyProps): ReactElement {
  const { session } = useSession();
  if (session.authenticated && session.user.roles.includes("ADMIN")) {
    return <>{children}</>;
  }

  return (
    <Stack spacing={2.5}>
      <Typography component="h1" variant="h2" sx={{ fontWeight: 750, letterSpacing: "-0.035em" }}>
        Access denied
      </Typography>
      <Typography color="text.secondary">
        You need the ADMIN role to manage {resourceName}.
      </Typography>
      <MuiLink
        component={RouterLink}
        to="/"
        underline="hover"
        sx={{ alignSelf: "flex-start", fontWeight: 700 }}
      >
        Back to home
      </MuiLink>
    </Stack>
  );
}
