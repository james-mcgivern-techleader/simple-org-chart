import {
  Alert,
  Box,
  CircularProgress,
  Link as MuiLink,
  Paper,
  Stack,
  Typography,
} from "@mui/material";
import { useCallback, useMemo, useState, type CSSProperties, type ReactElement } from "react";
import { Link as RouterLink, useSearchParams } from "react-router";

import { useSession } from "../../auth/session-context";
import type { UserSearchOption } from "../users/model";
import { OrgChartGraph } from "./graph";
import type { UserTreeNode } from "./model";
import { OrgChartSearch } from "./org-chart-search";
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
        {user.supplierName !== null ? `, contractor, supplier ${user.supplierName}` : ""}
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

type TeamKeyItem = NonNullable<UserTreeNode["team"]>;

function teamKeyItems(roots: UserTreeNode[]): TeamKeyItem[] {
  const teams = new Map<string, TeamKeyItem>();
  const remaining = [...roots];
  while (remaining.length > 0) {
    const user = remaining.pop()!;
    if (user.team !== null && !teams.has(user.team.id)) {
      teams.set(user.team.id, user.team);
    }
    remaining.push(...user.reports);
  }
  return [...teams.values()].sort((left, right) => left.name.localeCompare(right.name));
}

function TeamColourKey({ teams }: { teams: TeamKeyItem[] }): ReactElement | null {
  if (teams.length === 0) return null;

  return (
    <Box aria-label="Team colour key" component="section">
      <Typography component="h2" sx={{ fontSize: "0.9rem", fontWeight: 700, mb: 1 }}>
        Teams
      </Typography>
      <Box
        component="ul"
        sx={{
          display: "flex",
          flexWrap: "wrap",
          gap: { xs: 1.5, sm: 3 },
          listStyle: "none",
          m: 0,
          p: 0,
        }}
      >
        {teams.map((team) => (
          <Box
            component="li"
            key={team.id}
            sx={{ alignItems: "center", display: "flex", gap: 1, minWidth: "max-content" }}
          >
            <Box
              aria-label={`${team.name} colour: ${team.colour}`}
              role="img"
              sx={{
                bgcolor: team.colour,
                border: "1px solid",
                borderColor: "rgba(16, 24, 40, 0.22)",
                borderRadius: "2px",
                height: 14,
                width: 14,
              }}
            />
            <Typography component="span" sx={{ fontSize: "0.9rem" }}>{team.name}</Typography>
          </Box>
        ))}
      </Box>
    </Box>
  );
}

function focusedOption(roots: UserTreeNode[] | null, userId: string | null): UserSearchOption | null {
  if (roots === null || userId === null) return null;
  const matches: UserTreeNode[] = [];
  const remaining = [...roots];
  while (remaining.length > 0) {
    const user = remaining.pop()!;
    if (user.id === userId) matches.push(user);
    remaining.push(...user.reports);
  }
  if (matches.length !== 1) return null;
  const user = matches[0];
  return {
    id: user.id,
    fullName: user.fullName,
    email: user.email,
    jobRoleId: user.jobRole?.id ?? null,
    jobRoleName: user.jobRole?.name ?? null,
  };
}

export function OrgChartPage(): ReactElement {
  const [searchParams, setSearchParams] = useSearchParams();
  const requestedUserId = searchParams.get("userId");
  const userId = requestedUserId !== null && /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(requestedUserId)
    ? requestedUserId.toLowerCase()
    : requestedUserId;
  const { request } = useSession();
  const [reloadGeneration, setReloadGeneration] = useState(0);
  const loadState = useOrgChart(userId, reloadGeneration);
  const loadedRoots = loadState.status === "loaded" ? loadState.roots : null;
  const teams = useMemo(() => loadedRoots === null ? [] : teamKeyItems(loadedRoots), [loadedRoots]);
  const hydratedOption = useMemo(() => focusedOption(loadedRoots, userId), [loadedRoots, userId]);
  const [selection, setSelection] = useState<{
    userId: string | null;
    value: UserSearchOption | null | undefined;
  }>({ userId, value: undefined });
  // Keep a chosen option when navigation commits its ID; discard other local
  // edits when history moves to a different view.
  if (selection.userId !== userId) {
    setSelection({ userId, value: selection.value?.id === userId ? selection.value : undefined });
  }
  const selectedOption = selection.value === undefined ? hydratedOption : selection.value;
  const [failedRoots, setFailedRoots] = useState<UserTreeNode[] | null>(null);
  const graphRenderFailed = loadedRoots !== null && failedRoots === loadedRoots;
  const handleGraphRenderError = useCallback((): void => {
    setFailedRoots(loadedRoots);
  }, [loadedRoots]);
  const focusedError = userId !== null && (loadState.status === "error" || graphRenderFailed);
  const resetParams = new URLSearchParams(searchParams);
  resetParams.delete("userId");
  const resetLink = (
    <MuiLink
      component={RouterLink}
      to={{ search: resetParams.size > 0 ? `?${resetParams}` : "" }}
      onClick={() => setSelection({ userId: null, value: null })}
    >
      Reset search
    </MuiLink>
  );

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

      <OrgChartSearch
        key={userId === null ? "full" : `focused:${userId}`}
        disabled={loadState.status === "loading"}
        onSearch={(option) => {
          setSelection({ userId, value: option });
          if (option.id === userId) {
            setReloadGeneration((current) => current + 1);
          }
          const nextParams = new URLSearchParams(searchParams);
          nextParams.set("userId", option.id);
          setSearchParams(nextParams);
        }}
        request={request}
        value={selectedOption}
        onValueChange={(value) => setSelection({ userId, value })}
      />

      {userId !== null && !focusedError && <Box>{resetLink}</Box>}

      {loadState.status === "loading" && (
        <Box sx={{ display: "grid", minHeight: 240, placeItems: "center" }}>
          <CircularProgress aria-label="Loading org chart" />
        </Box>
      )}

      {focusedError && (
        <Alert severity="error">We couldn’t load the focused org chart. {resetLink}</Alert>
      )}

      {loadState.status === "error" && userId === null && (
        <Alert severity="error">We couldn’t load the org chart. Please try again.</Alert>
      )}

      {loadState.status === "loaded" && loadState.roots.length === 0 && (
        <Paper elevation={0} sx={{ border: "1px solid", borderColor: "divider", p: 4 }}>
          <Typography color="text.secondary">No users found.</Typography>
        </Paper>
      )}

      {loadState.status === "loaded" && loadState.roots.length > 0 && !focusedError && (
        <>
          {graphRenderFailed ? (
            <Alert severity="error">We couldn’t render the visual org chart.</Alert>
          ) : (
            <>
              <OrgChartGraph roots={loadState.roots} focusedUserId={userId ?? undefined} onRenderError={handleGraphRenderError} />
              <TeamColourKey teams={teams} />
            </>
          )}
          <AccessibleHierarchy roots={loadState.roots} />
        </>
      )}
    </Stack>
  );
}
