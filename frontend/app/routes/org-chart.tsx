import {
  Alert,
  Box,
  CircularProgress,
  Link as MuiLink,
  Paper,
  Stack,
  Typography,
} from "@mui/material";
import { useCallback, useEffect, useState, type CSSProperties, type ReactElement } from "react";
import { Link as RouterLink } from "react-router";

import { useSession } from "../auth/session-context";
import { OrgChartGraph } from "./org-chart-graph";
import type { UserTreeNode } from "./org-chart-model";

type LoadState =
  | { status: "loading" }
  | { status: "loaded"; roots: UserTreeNode[] }
  | { status: "error" };

const TEAM_COLOUR_PATTERN = /^#[0-9a-f]{6}$/;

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

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null;
}

function decodeTeam(value: unknown): UserTreeNode["team"] | undefined {
  if (value === null) {
    return null;
  }
  if (
    !isRecord(value)
    || typeof value.id !== "string"
    || typeof value.name !== "string"
    || typeof value.colour !== "string"
    || !TEAM_COLOUR_PATTERN.test(value.colour)
  ) {
    return undefined;
  }
  return { id: value.id, name: value.name, colour: value.colour };
}

function decodeJobRole(value: unknown): UserTreeNode["jobRole"] | undefined {
  if (value === null) {
    return null;
  }
  if (!isRecord(value) || typeof value.id !== "string" || typeof value.name !== "string") {
    return undefined;
  }
  return { id: value.id, name: value.name };
}

function decodeUserTreeNode(value: unknown): UserTreeNode | null {
  if (!isRecord(value)) {
    return null;
  }
  const team = decodeTeam(value.team);
  const jobRole = decodeJobRole(value.jobRole);
  if (
    typeof value.id !== "string" ||
    typeof value.fullName !== "string" ||
    typeof value.email !== "string" ||
    (value.managerId !== null && typeof value.managerId !== "string") ||
    team === undefined ||
    jobRole === undefined ||
    !Array.isArray(value.roles) ||
    value.roles.length === 0 ||
    !value.roles.every((role) => role === "USER" || role === "ADMIN") ||
    !Array.isArray(value.reports)
  ) {
    return null;
  }

  const reports: UserTreeNode[] = [];
  for (const reportValue of value.reports) {
    const report = decodeUserTreeNode(reportValue);
    if (!report || report.managerId !== value.id) {
      return null;
    }
    reports.push(report);
  }

  return {
    id: value.id,
    fullName: value.fullName,
    email: value.email,
    managerId: value.managerId,
    team,
    jobRole,
    roles: value.roles,
    reports,
  };
}

function decodeUserTree(value: unknown): UserTreeNode[] | null {
  if (!Array.isArray(value)) {
    return null;
  }
  const roots: UserTreeNode[] = [];
  for (const rootValue of value) {
    const root = decodeUserTreeNode(rootValue);
    if (!root || root.managerId !== null) {
      return null;
    }
    roots.push(root);
  }
  return roots;
}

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

export function OrgChartRoute(): ReactElement {
  const { request } = useSession();
  const [loadState, setLoadState] = useState<LoadState>({ status: "loading" });
  const [graphRenderFailed, setGraphRenderFailed] = useState(false);
  const handleGraphRenderError = useCallback((): void => setGraphRenderFailed(true), []);

  useEffect(() => {
    let active = true;

    async function loadTree(): Promise<void> {
      try {
        const result = await request("/api/org-chart");
        if (!active || result.kind === "anonymous") {
          return;
        }
        if (result.kind !== "success" || !result.response.ok) {
          setLoadState({ status: "error" });
          return;
        }
        const roots = decodeUserTree(await result.response.json());
        if (!active) {
          return;
        }
        setGraphRenderFailed(false);
        setLoadState(roots ? { status: "loaded", roots } : { status: "error" });
      } catch {
        if (active) {
          setLoadState({ status: "error" });
        }
      }
    }

    void loadTree();
    return () => {
      active = false;
    };
  }, [request]);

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

export default OrgChartRoute;
