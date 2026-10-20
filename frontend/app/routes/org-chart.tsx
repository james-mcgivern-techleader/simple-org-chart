import {
  Alert,
  Box,
  CircularProgress,
  Link as MuiLink,
  Paper,
  Stack,
  Typography,
} from "@mui/material";
import { Fragment, useEffect, useState, type CSSProperties, type ReactElement } from "react";
import Tree, { type CustomNodeElementProps, type RawNodeDatum } from "react-d3-tree";
import { Link as RouterLink } from "react-router";

import { useSession } from "../auth/session-context";
import type { LocalRole } from "../auth/session";

type UserTreeNode = {
  id: string;
  fullName: string;
  email: string;
  managerId: string | null;
  teamId: string | null;
  jobRole: string | null;
  roles: LocalRole[];
  reports: UserTreeNode[];
};

type Team = {
  id: string;
  colour: string;
};

type LoadState =
  | { status: "loading" }
  | { status: "loaded"; roots: UserTreeNode[]; teamColours: ReadonlyMap<string, string> }
  | { status: "error" };

const DEFAULT_CARD_COLOUR = "#ffffff";
const DARK_CARD_TEXT = "#000000";
const LIGHT_CARD_TEXT = "#ffffff";
const TEAM_COLOUR_PATTERN = /^#[0-9a-f]{6}$/;

const nodeCardStyle: CSSProperties = {
  boxSizing: "border-box",
  width: "240px",
  minHeight: "104px",
  padding: "14px 16px",
  border: "1px solid rgba(49, 87, 213, 0.22)",
  borderRadius: "12px",
  backgroundColor: DEFAULT_CARD_COLOUR,
  boxShadow: "0 8px 24px rgba(23, 33, 59, 0.12)",
  color: DARK_CARD_TEXT,
  fontFamily: "Inter, ui-sans-serif, system-ui, sans-serif",
};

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

function decodeUserTreeNode(value: unknown): UserTreeNode | null {
  if (
    !isRecord(value) ||
    typeof value.id !== "string" ||
    typeof value.fullName !== "string" ||
    typeof value.email !== "string" ||
    (value.managerId !== null && typeof value.managerId !== "string") ||
    (value.teamId !== null && typeof value.teamId !== "string") ||
    (value.jobRole !== null && typeof value.jobRole !== "string") ||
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
    teamId: value.teamId,
    jobRole: value.jobRole,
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

function decodeTeams(value: unknown): Team[] | null {
  if (!Array.isArray(value)) {
    return null;
  }
  const teams: Team[] = [];
  for (const item of value) {
    if (
      !isRecord(item) ||
      typeof item.id !== "string" ||
      typeof item.colour !== "string" ||
      !TEAM_COLOUR_PATTERN.test(item.colour)
    ) {
      return null;
    }
    teams.push({ id: item.id, colour: item.colour });
  }
  return teams;
}

function readableCardTextColour(backgroundColour: string): string {
  const channels = [1, 3, 5].map((offset) => Number.parseInt(backgroundColour.slice(offset, offset + 2), 16) / 255);
  const [red, green, blue] = channels.map((channel) => (
    channel <= 0.04045 ? channel / 12.92 : ((channel + 0.055) / 1.055) ** 2.4
  ));
  const luminance = 0.2126 * red + 0.7152 * green + 0.0722 * blue;
  return luminance > 0.179 ? DARK_CARD_TEXT : LIGHT_CARD_TEXT;
}

function toTreeDatum(user: UserTreeNode, teamColours: ReadonlyMap<string, string>): RawNodeDatum {
  return {
    name: user.fullName,
    attributes: {
      id: user.id,
      email: user.email,
      jobRole: user.jobRole ?? "",
      cardColour: teamColours.get(user.teamId ?? "") ?? DEFAULT_CARD_COLOUR,
    },
    children: user.reports.map((report) => toTreeDatum(report, teamColours)),
  };
}

function UserNode({ nodeDatum, toggleNode }: CustomNodeElementProps): ReactElement {
  const email = String(nodeDatum.attributes?.email ?? "");
  const jobRole = String(nodeDatum.attributes?.jobRole ?? "");
  const cardColour = String(nodeDatum.attributes?.cardColour ?? DEFAULT_CARD_COLOUR);
  const cardTextColour = readableCardTextColour(cardColour);
  const hasReports = Boolean(nodeDatum.children?.length);

  return (
    <foreignObject height="124" width="260" x="-130" y="-62">
      <div style={{ ...nodeCardStyle, backgroundColor: cardColour, color: cardTextColour }}>
        <div style={{ fontSize: "16px", fontWeight: 750, lineHeight: 1.25 }}>{nodeDatum.name}</div>
        {jobRole && (
          <div style={{ color: cardTextColour, fontSize: "13px", fontWeight: 700, marginTop: "5px" }}>
            {jobRole}
          </div>
        )}
        <div style={{ color: cardTextColour, fontSize: "12px", marginTop: "5px", overflowWrap: "anywhere" }}>
          {email}
        </div>
        {hasReports && (
          <button
            aria-expanded={!nodeDatum.__rd3t.collapsed}
            aria-label={`${nodeDatum.name}: ${nodeDatum.__rd3t.collapsed ? "show" : "hide"} reports`}
            onClick={(event) => {
              event.stopPropagation();
              toggleNode();
            }}
            style={{
              marginTop: "8px",
              padding: 0,
              border: 0,
              background: "transparent",
              color: cardTextColour,
              cursor: "pointer",
              font: "inherit",
              fontSize: "12px",
              fontWeight: 700,
            }}
            type="button"
          >
            {nodeDatum.__rd3t.collapsed ? "Show reports" : "Hide reports"}
          </button>
        )}
      </div>
    </foreignObject>
  );
}

function AccessibleUser({ user }: { user: UserTreeNode }): ReactElement {
  return (
    <li>
      <span>
        {user.fullName}
        {user.jobRole ? `, ${user.jobRole}` : ""}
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

function AccessibleHierarchy({ root }: { root: UserTreeNode }): ReactElement {
  return (
    <ul aria-label={`${root.fullName} reporting hierarchy`} style={screenReaderOnlyStyle}>
      <AccessibleUser user={root} />
    </ul>
  );
}

export function OrgChartRoute(): ReactElement {
  const { request } = useSession();
  const [loadState, setLoadState] = useState<LoadState>({ status: "loading" });

  useEffect(() => {
    let active = true;

    async function loadTree(): Promise<void> {
      try {
        const [treeResult, teamsResult] = await Promise.all([
          request("/api/users/tree"),
          request("/api/teams"),
        ]);
        if (!active || treeResult.kind === "anonymous" || teamsResult.kind === "anonymous") {
          return;
        }
        if (
          treeResult.kind !== "success" ||
          teamsResult.kind !== "success" ||
          !treeResult.response.ok ||
          !teamsResult.response.ok
        ) {
          setLoadState({ status: "error" });
          return;
        }
        const [roots, teams] = await Promise.all([
          treeResult.response.json().then(decodeUserTree),
          teamsResult.response.json().then(decodeTeams),
        ]);
        setLoadState(roots && teams
          ? {
              status: "loaded",
              roots,
              teamColours: new Map(teams.map((team) => [team.id, team.colour])),
            }
          : { status: "error" });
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
          Explore reporting lines across the organisation. Drag to pan, scroll to zoom, and use each manager card to hide or show reports.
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

      {loadState.status === "loaded" && loadState.roots.map((root) => (
        <Fragment key={root.id}>
          <Paper
            aria-label={`${root.fullName} reporting tree`}
            elevation={0}
            role="region"
            sx={{
              height: { xs: 440, md: 520 },
              overflow: "hidden",
              border: "1px solid",
              borderColor: "divider",
              bgcolor: "rgba(246, 248, 252, 0.72)",
            }}
          >
            <Tree
              data={toTreeDatum(root, loadState.teamColours)}
              hasInteractiveNodes
              nodeSize={{ x: 310, y: 310 }}
              orientation="horizontal"
              pathFunc="step"
              renderCustomNodeElement={(properties) => <UserNode {...properties} />}
              scaleExtent={{ min: 0.35, max: 1.5 }}
              separation={{ siblings: 1.15, nonSiblings: 1.35 }}
              translate={{ x: 150, y: 250 }}
              zoom={0.78}
            />
          </Paper>
          <AccessibleHierarchy root={root} />
        </Fragment>
      ))}
    </Stack>
  );
}

export default OrgChartRoute;
