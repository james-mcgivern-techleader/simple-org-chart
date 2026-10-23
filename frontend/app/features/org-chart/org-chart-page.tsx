import {
  Alert,
  Box,
  CircularProgress,
  Link as MuiLink,
  Paper,
  Stack,
  Typography,
} from "@mui/material";
import { useCallback, useState, type CSSProperties, type ReactElement } from "react";
import { Link as RouterLink } from "react-router";

import { OrgChartGraph } from "./graph";
import type { UserTreeNode } from "./model";
import { useOrgChart } from "./use-org-chart";

const screenReaderOnlyStyle: CSSProperties = {
  position: "absolute",
  width: "1px",
  height: "1px",
  padding: 0,
  margin: "-1px",
  overflow: "hidden",
  clip: "rect(0 0 0 0)",
  whiteSpace: "nowrap",
  border: 0,
};

function AccessibleUser({ user }: { user: UserTreeNode }): ReactElement {
  return (
    <li>
      <span>
        {user.fullName}
        {user.jobRole ? `, ${user.jobRole.name}` : ""}
        {`, ${user.email}`}
      </span>
      {user.reports.length > 0 && (
        <ul>
          {user.reports.map((report) => <AccessibleUser key={report.id} user={report} />)}
        </ul>
      )}
    </li>
  );
}

function AccessibleHierarchy({ roots }: { roots: UserTreeNode[] }): ReactElement {
  return (
    <ul aria-label="Organisation reporting hierarchy" style={screenReaderOnlyStyle}>
      {roots.map((root) => <AccessibleUser key={root.id} user={root} />)}
    </ul>
  );
}

export function OrgChartPage(): ReactElement {
  const loadState = useOrgChart();
  const loadedRoots = loadState.status === "loaded" ? loadState.roots : null;
  const [failedRoots, setFailedRoots] = useState<UserTreeNode[] | null>(null);
  const graphRenderFailed = loadedRoots !== null && failedRoots === loadedRoots;
  const handleGraphRenderError = useCallback((): void => {
    setFailedRoots(loadedRoots);
  }, [loadedRoots]);

  return (
    <Stack spacing={3.5}>
      <Stack spacing={1.5}>
        <MuiLink component={RouterLink} to="/" underline="hover" sx={{ alignSelf: "flex-start", fontWeight: 700 }}>
          Back to home
        </MuiLink>
        <Typography component="h1" variant="h2" sx={{ fontWeight: 750, letterSpacing: "-0.035em" }}>
          Org Chart
        </Typography>
        <Typography color="text.secondary" sx={{ fontSize: "1.08rem" }}>
          Explore reporting lines across the organisation. Drag to pan, scroll to zoom, and select an employee for details and report controls.
        </Typography>
      </Stack>

      {loadState.status === "loading" && (
        <Box sx={{ display: "grid", minHeight: 240, placeItems: "center" }}>
          <CircularProgress aria-label="Loading org chart" />
        </Box>
      )}

      {loadState.status === "error" && (
        <Alert severity="error">We couldn’t load the org chart. Please try again.</Alert>
      )}

      {loadState.status === "loaded" && loadState.roots.length === 0 && (
        <Paper elevation={0} sx={{ border: "1px solid", borderColor: "divider", p: 4 }}>
          <Typography color="text.secondary">No users found.</Typography>
        </Paper>
      )}

      {loadState.status === "loaded" && loadState.roots.length > 0 && (
        <>
          {graphRenderFailed ? (
            <Alert severity="error">We couldn’t render the visual org chart.</Alert>
          ) : (
            <OrgChartGraph roots={loadState.roots} onRenderError={handleGraphRenderError} />
          )}
          <AccessibleHierarchy roots={loadState.roots} />
        </>
      )}
    </Stack>
  );
}
