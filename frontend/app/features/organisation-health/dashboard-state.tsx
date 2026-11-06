import { Alert, Box, Button, Paper, Skeleton, Stack, Typography } from "@mui/material";
import type { ReactElement } from "react";
import { Link as RouterLink } from "react-router";

export function HealthDashboardSkeleton(): ReactElement {
  return (
    <Stack aria-label="Loading organisation health" role="status" spacing={3}>
      <Box sx={{ display: "grid", gap: 2, gridTemplateColumns: { xs: "1fr", sm: "repeat(3, minmax(0, 1fr))" } }}>
        {[0, 1, 2].map((item) => (
          <Paper elevation={0} key={item} sx={{ border: "1px solid", borderColor: "divider", borderRadius: 3, p: 3 }}>
            <Skeleton height={44} width="38%" />
            <Skeleton width="55%" />
          </Paper>
        ))}
      </Box>
      <Paper elevation={0} sx={{ border: "1px solid", borderColor: "divider", borderRadius: 3, p: 3 }}>
        <Skeleton height={30} width="28%" />
        <Skeleton height={42} />
        <Skeleton height={42} width="74%" />
        <Skeleton height={42} width="45%" />
      </Paper>
    </Stack>
  );
}

export function HealthDashboardError({ retry }: { retry: () => void }): ReactElement {
  return (
    <Stack spacing={2.5}>
      <Alert
        action={<Button color="inherit" onClick={retry} size="small">Try again</Button>}
        severity="error"
      >
        <Typography sx={{ fontWeight: 750 }}>We couldn’t load organisation health.</Typography>
        <Typography component="span">Try again, or continue to the org chart and your profile.</Typography>
      </Alert>
      <Stack direction={{ xs: "column", sm: "row" }} spacing={1.5}>
        <Button component={RouterLink} to="/org-chart" variant="contained">View org chart</Button>
        <Button component={RouterLink} to="/profile" variant="outlined">Edit my profile</Button>
      </Stack>
    </Stack>
  );
}
