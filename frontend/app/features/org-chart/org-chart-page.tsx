import {
  Alert,
  Box,
  CircularProgress,
  Link as MuiLink,
  Paper,
  Stack,
  Typography,
} from "@mui/material";
import { useCallback, useEffect, useMemo, useState, type CSSProperties, type ReactElement } from "react";
import { Link as RouterLink, useLocation, useSearchParams } from "react-router";

import { useSession } from "../../auth/session-context";
import { getTeam } from "../teams/api";
import type { Team } from "../teams/model";
import type { UserSearchOption } from "../users/model";
import { loadReportsByManagerId } from "./api";
import { OrgChartGraph } from "./graph";
import type { OrgChartFocus, UserTreeNode } from "./model";
import {
  OrgChartSearch,
  type OrgChartSearchMode,
  type OrgChartSearchSelection,
} from "./org-chart-search";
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

function mergeTeamKeyItems(...teamLists: TeamKeyItem[][]): TeamKeyItem[] {
  const teams = new Map<string, TeamKeyItem>();
  for (const team of teamLists.flat()) {
    if (!teams.has(team.id)) teams.set(team.id, team);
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
  const location = useLocation();
  const requestedUserId = searchParams.get("userId");
  const requestedTeamId = searchParams.get("teamId");
  const userId = requestedUserId !== null && /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(requestedUserId)
    ? requestedUserId.toLowerCase()
    : requestedUserId;
  const teamId = requestedTeamId !== null && /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(requestedTeamId)
    ? requestedTeamId.toLowerCase()
    : requestedTeamId;
  const ambiguousFocus = userId !== null && teamId !== null;
  const focus: OrgChartFocus = ambiguousFocus
    ? null
    : userId !== null
      ? { kind: "user", id: userId }
      : teamId !== null
        ? { kind: "team", id: teamId }
        : null;
  const fullOrg = !ambiguousFocus && focus === null && searchParams.get("full") === "true";
  const focusKey = ambiguousFocus ? "ambiguous" : focus === null ? "full" : `${focus.kind}:${focus.id}`;
  const { request } = useSession();
  const [reloadGeneration, setReloadGeneration] = useState(0);
  const loadState = useOrgChart(focus, reloadGeneration, !ambiguousFocus, fullOrg);
  const loadedRoots = loadState.status === "loaded" ? loadState.roots : null;
  const [dynamicallyLoadedTeams, setDynamicallyLoadedTeams] = useState<{
    roots: UserTreeNode[] | null;
    teams: TeamKeyItem[];
  }>({ roots: null, teams: [] });
  const teams = useMemo(() => mergeTeamKeyItems(
    loadedRoots === null ? [] : teamKeyItems(loadedRoots),
    dynamicallyLoadedTeams.roots === loadedRoots ? dynamicallyLoadedTeams.teams : [],
  ), [dynamicallyLoadedTeams, loadedRoots]);
  const hydratedUserOption = useMemo(() => focusedOption(loadedRoots, userId), [loadedRoots, userId]);
  const [teamHydration, setTeamHydration] = useState<{
    teamId: string | null;
    reloadGeneration: number;
    status: "idle" | "loading" | "loaded" | "error";
    team: Team | null;
  }>(() => teamId === null || ambiguousFocus
    ? { teamId: null, reloadGeneration, status: "idle", team: null }
    : { teamId, reloadGeneration, status: "loading", team: null });
  const currentTeamHydration = !ambiguousFocus && teamId !== null
    && teamHydration.teamId === teamId && teamHydration.reloadGeneration === reloadGeneration
    ? teamHydration
    : teamId === null || ambiguousFocus
      ? { teamId: null, reloadGeneration, status: "idle" as const, team: null }
      : { teamId, reloadGeneration, status: "loading" as const, team: null };

  useEffect(() => {
    if (ambiguousFocus || teamId === null) return;
    const controller = new AbortController();
    void getTeam((input, init = {}) => request(input, { ...init, signal: controller.signal }), teamId).then((result) => {
      if (controller.signal.aborted) return;
      setTeamHydration(result.status === "success"
        ? { teamId, reloadGeneration, status: "loaded", team: result.team }
        : { teamId, reloadGeneration, status: "error", team: null });
    });
    return () => controller.abort();
  }, [ambiguousFocus, reloadGeneration, request, teamId]);

  const hydratedSelection: OrgChartSearchSelection | null = focus?.kind === "user" && hydratedUserOption !== null
    ? { kind: "user", option: hydratedUserOption }
    : focus?.kind === "team" && currentTeamHydration.status === "loaded" && currentTeamHydration.team !== null
      ? { kind: "team", option: currentTeamHydration.team }
      : null;
  const [selection, setSelection] = useState<{
    focusKey: string;
    value: OrgChartSearchSelection | null | undefined;
  }>({ focusKey, value: undefined });
  // Keep a chosen option when navigation commits its ID; discard other local
  // edits when history moves to a different view.
  if (selection.focusKey !== focusKey) {
    const selectionKey = selection.value === null || selection.value === undefined
      ? null
      : `${selection.value.kind}:${selection.value.option.id}`;
    setSelection({ focusKey, value: selectionKey === focusKey ? selection.value : undefined });
  }
  const selectedOption = selection.focusKey === focusKey && selection.value !== undefined
    ? selection.value
    : hydratedSelection;
  const historyMode = typeof location.state === "object" && location.state !== null
    && "orgChartSearchMode" in location.state
    && (location.state.orgChartSearchMode === "user" || location.state.orgChartSearchMode === "team")
    ? location.state.orgChartSearchMode
    : null;
  const expectedMode: OrgChartSearchMode = focus?.kind ?? historyMode ?? "user";
  const [mode, setMode] = useState<OrgChartSearchMode>(expectedMode);
  if (mode !== expectedMode) setMode(expectedMode);
  const [failedRoots, setFailedRoots] = useState<UserTreeNode[] | null>(null);
  const graphRenderFailed = loadedRoots !== null && failedRoots === loadedRoots;
  const handleGraphRenderError = useCallback((): void => {
    setFailedRoots(loadedRoots);
  }, [loadedRoots]);
  const handleLoadReports = useCallback(
    (managerId: string, signal: AbortSignal) => loadReportsByManagerId(request, managerId, signal),
    [request],
  );
  const handleReportsLoaded = useCallback((reports: UserTreeNode[]): void => {
    const reportTeams = teamKeyItems(reports);
    if (reportTeams.length === 0) return;
    setDynamicallyLoadedTeams((current) => ({
      roots: loadedRoots,
      teams: mergeTeamKeyItems(current.roots === loadedRoots ? current.teams : [], reportTeams),
    }));
  }, [loadedRoots]);
  const focusedError = focus !== null && (
    loadState.status === "error"
    || graphRenderFailed
    || (focus.kind === "team" && currentTeamHydration.status === "error")
  );
  const emptyTeamHydrationLoading = loadState.status === "loaded"
    && loadState.roots.length === 0
    && focus?.kind === "team"
    && currentTeamHydration.status === "loading";
  const resetParams = new URLSearchParams(searchParams);
  resetParams.delete("userId");
  resetParams.delete("teamId");
  const fullOrgParams = new URLSearchParams(resetParams);
  fullOrgParams.set("full", "true");
  const resetLink = (
    <MuiLink
      component={RouterLink}
      to={{ search: resetParams.size > 0 ? `?${resetParams}` : "" }}
      state={{ orgChartSearchMode: mode }}
      onClick={() => setSelection({ focusKey: "full", value: null })}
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
        disabled={loadState.status === "loading"}
        mode={mode}
        onModeChange={(nextMode) => {
          setMode(nextMode);
          setSelection({ focusKey: "full", value: null });
          const nextParams = new URLSearchParams(searchParams);
          nextParams.delete("userId");
          nextParams.delete("teamId");
          setSearchParams(nextParams, { state: { orgChartSearchMode: nextMode } });
        }}
        onSearch={(nextSelection) => {
          const nextFocusKey = `${nextSelection.kind}:${nextSelection.option.id}`;
          // Keep the selected label through the render that precedes the URL
          // navigation; the focus-key reconciliation retains it once the new
          // parameter becomes current.
          setSelection({ focusKey, value: nextSelection });
          if (nextFocusKey === focusKey) {
            setReloadGeneration((current) => current + 1);
          }
          const nextParams = new URLSearchParams(searchParams);
          nextParams.delete("userId");
          nextParams.delete("teamId");
          nextParams.delete("full");
          nextParams.set(nextSelection.kind === "user" ? "userId" : "teamId", nextSelection.option.id);
          setSearchParams(nextParams, { state: { orgChartSearchMode: nextSelection.kind } });
        }}
        request={request}
        value={selectedOption}
        onValueChange={(value) => setSelection({ focusKey, value })}
      />

      {focus !== null && !focusedError && <Box>{resetLink}</Box>}

      {ambiguousFocus && (
        <Alert severity="error">Choose either a user or a team in the URL, not both. {resetLink}</Alert>
      )}

      {(loadState.status === "loading" || emptyTeamHydrationLoading) && !ambiguousFocus && (
        <Box sx={{ display: "grid", minHeight: 240, placeItems: "center" }}>
          <CircularProgress aria-label="Loading org chart" />
        </Box>
      )}

      {focusedError && (
        <Alert severity="error">We couldn’t load the focused org chart. {resetLink}</Alert>
      )}

      {loadState.status === "error" && focus === null && !ambiguousFocus && (
        <Alert severity="error">We couldn’t load the org chart. Please try again.</Alert>
      )}

      {loadState.status === "loaded" && loadState.roots.length === 0
        && !focusedError && !emptyTeamHydrationLoading && (
        <Paper elevation={0} sx={{ border: "1px solid", borderColor: "divider", p: 4 }}>
          <Typography color="text.secondary">
            {focus?.kind === "team" && currentTeamHydration.team !== null
              ? `No users found in ${currentTeamHydration.team.name}.`
              : "No users found."}
          </Typography>
        </Paper>
      )}

      {loadState.status === "loaded" && loadState.roots.length > 0 && !focusedError && (
        <>
          {graphRenderFailed ? (
            <Alert severity="error">We couldn’t render the visual org chart.</Alert>
          ) : (
            <>
              <OrgChartGraph
                roots={loadState.roots}
                focusedUserId={focus?.kind === "user" ? focus.id : undefined}
                initialExpansion={fullOrg || focus?.kind === "team" ? "all" : "progressive"}
                loadReports={focus === null && !fullOrg ? handleLoadReports : undefined}
                onRenderError={handleGraphRenderError}
                onReportsLoaded={handleReportsLoaded}
              />
              <Box
                aria-label="Org chart controls"
                component="section"
                sx={{ alignItems: "flex-start", display: "flex", flexWrap: "wrap", gap: 2 }}
              >
                <TeamColourKey teams={teams} />
                {!fullOrg && (
                  <Box sx={{ ml: "auto" }}>
                    <MuiLink
                      component={RouterLink}
                      state={{ orgChartSearchMode: mode }}
                      to={{ search: `?${fullOrgParams}` }}
                      onClick={() => setSelection({ focusKey: "full", value: null })}
                    >
                      Show full org
                    </MuiLink>
                  </Box>
                )}
              </Box>
            </>
          )}
          <AccessibleHierarchy roots={loadState.roots} />
        </>
      )}
    </Stack>
  );
}
