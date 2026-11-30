import {
  Alert,
  Box,
  CircularProgress,
  Link as MuiLink,
  Paper,
  Stack,
  Typography,
} from "@mui/material";
import {
  useCallback,
  useEffect,
  useMemo,
  useState,
  type CSSProperties,
  type ReactElement,
} from "react";
import { Link as RouterLink, useLocation, useNavigate, useSearchParams } from "react-router";

import type { DirectoryPersonSummary } from "../../api/generated/types.gen";
import { useSession } from "../../auth/session-context";
import { getTeam } from "../teams/api";
import type { Team } from "../teams/model";
import { loadReportsByPositionId } from "./api";
import { OrgChartGraph } from "./graph";
import type { OrgChartFocus, PositionTreeNode } from "./model";
import {
  OrgChartSearch,
  type OrgChartSearchMode,
  type OrgChartSearchSelection,
} from "./org-chart-search";
import { TeamColourKey } from "./team-colour-key";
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

const focusedHierarchyStyle: CSSProperties = {
  position: "relative",
  width: "auto",
  height: "auto",
  padding: "16px",
  margin: 0,
  overflow: "visible",
  clip: "auto",
  whiteSpace: "normal",
  border: "1px solid",
};

function AccessibleUser({ user }: { user: PositionTreeNode }): ReactElement {
  const occupant = user.occupant;
  return (
    <li>
      <span>
        {occupant === null ? "Vacant" : occupant.fullName}
        {occupant?.supplierName ? `, contractor, supplier ${occupant.supplierName}` : ""}
        {user.jobRole ? `, ${user.jobRole.name}` : ""}
        {occupant !== null
          ? occupant.email
            ? `, ${occupant.email}`
            : ""
          : `${user.team ? `, ${user.team.name}` : ""}, ${user.reportCount} ${user.reportCount === 1 ? "report" : "reports"}`}
      </span>
      {occupant !== null && (
        <MuiLink
          aria-label={`View profile for ${occupant.fullName}`}
          component={RouterLink}
          to={`/directory/people/${encodeURIComponent(occupant.id)}`}
        >
          View profile
        </MuiLink>
      )}
      {user.reports.length > 0 && (
        <ul>
          {user.reports.map((report) => (
            <AccessibleUser key={report.id} user={report} />
          ))}
        </ul>
      )}
    </li>
  );
}

function AccessibleHierarchy({ roots }: { roots: PositionTreeNode[] }): ReactElement {
  const [focused, setFocused] = useState(false);
  return (
    <Box
      aria-label="Organisation reporting hierarchy"
      component="ul"
      onBlurCapture={(event) => {
        if (!event.currentTarget.contains(event.relatedTarget as Node | null)) setFocused(false);
      }}
      onFocusCapture={() => setFocused(true)}
      style={focused ? focusedHierarchyStyle : screenReaderOnlyStyle}
      sx={focused ? { bgcolor: "background.paper", borderColor: "divider" } : undefined}
    >
      {roots.map((root) => (
        <AccessibleUser key={root.id} user={root} />
      ))}
    </Box>
  );
}

type TeamKeyItem = NonNullable<PositionTreeNode["team"]>;

function teamKeyItems(roots: PositionTreeNode[]): TeamKeyItem[] {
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

function focusedOption(
  roots: PositionTreeNode[] | null,
  userId: string | null,
): DirectoryPersonSummary | null {
  if (roots === null || userId === null) return null;
  const matches: PositionTreeNode[] = [];
  const remaining = [...roots];
  while (remaining.length > 0) {
    const user = remaining.pop()!;
    if (user.occupant?.id === userId) matches.push(user);
    remaining.push(...user.reports);
  }
  if (matches.length !== 1) return null;
  const user = matches[0];
  return user.occupant
    ? {
        personId: user.occupant.id,
        friendlyName: user.occupant.fullName,
        fullName: user.occupant.fullName,
        jobRole: user.jobRole.name,
        positionId: user.id,
        snippet: null,
        team: user.team?.name ?? null,
      }
    : null;
}

// eslint-disable-next-line max-lines-per-function, complexity -- legacy complexity debt
export function OrgChartPage(): ReactElement {
  const [searchParams, setSearchParams] = useSearchParams();
  const location = useLocation();
  const navigate = useNavigate();
  const requestedUserId = searchParams.get("userId");
  const requestedTeamId = searchParams.get("teamId");
  const userId =
    requestedUserId !== null &&
    /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(requestedUserId)
      ? requestedUserId.toLowerCase()
      : requestedUserId;
  const teamId =
    requestedTeamId !== null &&
    /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(requestedTeamId)
      ? requestedTeamId.toLowerCase()
      : requestedTeamId;
  const requestedPositionId = searchParams.get("positionId");
  const positionId = requestedPositionId?.toLowerCase() ?? null;
  const ambiguousFocus =
    [userId, teamId, positionId].filter((id) => id !== null).length > 1 ||
    ["userId", "teamId", "positionId"].some((key) => searchParams.getAll(key).length > 1);
  const focus: OrgChartFocus = ambiguousFocus
    ? null
    : userId !== null
      ? { kind: "user", id: userId }
      : positionId !== null
        ? { kind: "position", id: positionId }
        : teamId !== null
          ? { kind: "team", id: teamId }
          : null;
  const focusKey = ambiguousFocus
    ? "ambiguous"
    : focus === null
      ? "full"
      : `${focus.kind}:${focus.id}`;
  const { request, session } = useSession();
  const isAdmin = session.authenticated && session.user.roles.includes("ADMIN");
  const [reloadGeneration, setReloadGeneration] = useState(0);
  const loadState = useOrgChart(focus, reloadGeneration, !ambiguousFocus);
  const loadedRoots = loadState.status === "loaded" ? loadState.roots : null;
  const [dynamicallyLoadedReports, setDynamicallyLoadedReports] = useState<{
    roots: PositionTreeNode[] | null;
    reportsByParent: Map<string, PositionTreeNode[]>;
  }>({ roots: null, reportsByParent: new Map() });
  const teams = useMemo(
    () =>
      mergeTeamKeyItems(
        loadedRoots === null ? [] : teamKeyItems(loadedRoots),
        dynamicallyLoadedReports.roots === loadedRoots
          ? teamKeyItems([...dynamicallyLoadedReports.reportsByParent.values()].flat())
          : [],
      ),
    [dynamicallyLoadedReports, loadedRoots],
  );
  const accessibleRoots = useMemo(() => {
    const childrenByParent =
      dynamicallyLoadedReports.roots === loadedRoots
        ? dynamicallyLoadedReports.reportsByParent
        : new Map<string, PositionTreeNode[]>();
    const includeReports = (position: PositionTreeNode): PositionTreeNode => {
      const loadedReports = childrenByParent.get(position.id);
      return {
        ...position,
        reportCount: loadedReports?.length ?? position.reportCount,
        reports: (loadedReports ?? position.reports).map(includeReports),
      };
    };
    return loadedRoots?.map(includeReports) ?? [];
  }, [dynamicallyLoadedReports, loadedRoots]);
  const hydratedUserOption = useMemo(
    () => focusedOption(loadedRoots, userId),
    [loadedRoots, userId],
  );
  const [teamHydration, setTeamHydration] = useState<{
    teamId: string | null;
    reloadGeneration: number;
    status: "idle" | "loading" | "loaded" | "error";
    team: Team | null;
  }>(() =>
    teamId === null || ambiguousFocus
      ? { teamId: null, reloadGeneration, status: "idle", team: null }
      : { teamId, reloadGeneration, status: "loading", team: null },
  );
  const currentTeamHydration =
    !ambiguousFocus &&
    teamId !== null &&
    teamHydration.teamId === teamId &&
    teamHydration.reloadGeneration === reloadGeneration
      ? teamHydration
      : teamId === null || ambiguousFocus
        ? { teamId: null, reloadGeneration, status: "idle" as const, team: null }
        : { teamId, reloadGeneration, status: "loading" as const, team: null };

  useEffect(() => {
    if (ambiguousFocus || teamId === null) return;
    const controller = new AbortController();
    void getTeam(
      (input, init = {}) => request(input, { ...init, signal: controller.signal }),
      teamId,
    ).then((result) => {
      if (controller.signal.aborted) return;
      setTeamHydration(
        result.status === "success"
          ? { teamId, reloadGeneration, status: "loaded", team: result.team }
          : { teamId, reloadGeneration, status: "error", team: null },
      );
    });
    return () => controller.abort();
  }, [ambiguousFocus, reloadGeneration, request, teamId]);

  const hydratedSelection: OrgChartSearchSelection | null =
    focus?.kind === "user" && hydratedUserOption !== null
      ? { kind: "user", option: hydratedUserOption }
      : focus?.kind === "team" &&
          currentTeamHydration.status === "loaded" &&
          currentTeamHydration.team !== null
        ? { kind: "team", option: currentTeamHydration.team }
        : null;
  const [selection, setSelection] = useState<{
    focusKey: string;
    value: OrgChartSearchSelection | null | undefined;
  }>({ focusKey, value: undefined });
  // Keep a chosen option when navigation commits its ID; discard other local
  // edits when history moves to a different view.
  if (selection.focusKey !== focusKey) {
    const selectionKey =
      selection.value === null || selection.value === undefined
        ? null
        : `${selection.value.kind}:${
            selection.value.kind === "user"
              ? selection.value.option.personId
              : selection.value.option.id
          }`;
    setSelection({ focusKey, value: selectionKey === focusKey ? selection.value : undefined });
  }
  const selectedOption =
    selection.focusKey === focusKey && selection.value !== undefined
      ? selection.value
      : hydratedSelection;
  const historyMode =
    typeof location.state === "object" &&
    location.state !== null &&
    "orgChartSearchMode" in location.state &&
    (location.state.orgChartSearchMode === "user" || location.state.orgChartSearchMode === "team")
      ? location.state.orgChartSearchMode
      : null;
  const expectedMode: OrgChartSearchMode =
    (focus?.kind === "position" ? "user" : focus?.kind) ?? historyMode ?? "user";
  const [mode, setMode] = useState<OrgChartSearchMode>(expectedMode);
  if (mode !== expectedMode) setMode(expectedMode);
  const [failedRoots, setFailedRoots] = useState<PositionTreeNode[] | null>(null);
  const graphRenderFailed = loadedRoots !== null && failedRoots === loadedRoots;
  const handleGraphRenderError = useCallback((): void => {
    setFailedRoots(loadedRoots);
  }, [loadedRoots]);
  const handleLoadReports = useCallback(
    (managerId: string, signal: AbortSignal) => loadReportsByPositionId(request, managerId, signal),
    [request],
  );
  const handleReportsLoaded = useCallback(
    (reports: PositionTreeNode[], managerPositionId: string): void => {
      setDynamicallyLoadedReports((current) => ({
        roots: loadedRoots,
        reportsByParent: new Map(current.roots === loadedRoots ? current.reportsByParent : []).set(
          managerPositionId,
          reports,
        ),
      }));
    },
    [loadedRoots],
  );
  const handleEditPosition = useCallback(
    (editedPositionId: string): void => {
      navigate(`/positions?editPositionId=${encodeURIComponent(editedPositionId)}`);
    },
    [navigate],
  );
  const handleViewProfile = useCallback(
    (personId: string): void => {
      navigate(`/directory/people/${encodeURIComponent(personId)}`);
    },
    [navigate],
  );
  const focusedError =
    focus !== null &&
    (loadState.status === "error" ||
      graphRenderFailed ||
      (focus.kind === "team" && currentTeamHydration.status === "error"));
  const emptyTeamHydrationLoading =
    loadState.status === "loaded" &&
    loadState.roots.length === 0 &&
    focus?.kind === "team" &&
    currentTeamHydration.status === "loading";
  const resetParams = new URLSearchParams(searchParams);
  resetParams.delete("userId");
  resetParams.delete("teamId");
  resetParams.delete("positionId");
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
        <MuiLink
          component={RouterLink}
          to="/"
          underline="hover"
          sx={{ alignSelf: "flex-start", fontWeight: 700 }}
        >
          Back to home
        </MuiLink>
        <Typography component="h1" variant="h2" sx={{ fontWeight: 750, letterSpacing: "-0.035em" }}>
          Org Chart
        </Typography>
        <Typography color="text.secondary" sx={{ fontSize: "1.08rem" }}>
          Explore reporting lines across the organisation. Drag to pan, scroll to zoom, and select a
          position for details and report controls.
        </Typography>
      </Stack>

      <OrgChartSearch
        contextKey={focusKey}
        disabled={loadState.status === "loading"}
        mode={mode}
        onModeChange={(nextMode) => {
          setMode(nextMode);
          setSelection({ focusKey: "full", value: null });
          const nextParams = new URLSearchParams(searchParams);
          nextParams.delete("userId");
          nextParams.delete("teamId");
          nextParams.delete("positionId");
          setSearchParams(nextParams, { state: { orgChartSearchMode: nextMode } });
        }}
        onSearch={(nextSelection) => {
          const nextFocusKey = `${nextSelection.kind}:${
            nextSelection.kind === "user" ? nextSelection.option.personId : nextSelection.option.id
          }`;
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
          nextParams.delete("positionId");
          nextParams.set(
            nextSelection.kind === "user" ? "userId" : "teamId",
            nextSelection.kind === "user" ? nextSelection.option.personId : nextSelection.option.id,
          );
          setSearchParams(nextParams, { state: { orgChartSearchMode: nextSelection.kind } });
        }}
        request={request}
        value={selectedOption}
        onValueChange={(value) => setSelection({ focusKey, value })}
      />

      {focus !== null && !focusedError && <Box>{resetLink}</Box>}

      {ambiguousFocus && (
        <Alert severity="error">Choose one user, position, or team in the URL. {resetLink}</Alert>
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

      {loadState.status === "loaded" &&
        loadState.roots.length === 0 &&
        !focusedError &&
        !emptyTeamHydrationLoading && (
          <Paper elevation={0} sx={{ border: "1px solid", borderColor: "divider", p: 4 }}>
            <Typography color="text.secondary">
              {focus?.kind === "team" && currentTeamHydration.team !== null
                ? `No positions found in ${currentTeamHydration.team.name}.`
                : "No positions found."}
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
                focusedPositionId={focus?.kind === "position" ? focus.id : undefined}
                focusedUserId={focus?.kind === "user" ? focus.id : undefined}
                initialExpansion={focus?.kind === "team" ? "all" : "progressive"}
                loadReports={focus === null ? handleLoadReports : undefined}
                onEditPosition={isAdmin ? handleEditPosition : undefined}
                onViewProfile={handleViewProfile}
                onRenderError={handleGraphRenderError}
                onReportsLoaded={handleReportsLoaded}
              />
              <Box
                aria-label="Org chart controls"
                component="section"
                sx={{ alignItems: "flex-start", display: "flex", flexWrap: "wrap", gap: 2 }}
              >
                <TeamColourKey teams={teams} />
                <Box sx={{ ml: "auto" }}>
                  <MuiLink component={RouterLink} to="/full-org-chart">
                    Show full org
                  </MuiLink>
                </Box>
              </Box>
            </>
          )}
          <AccessibleHierarchy roots={accessibleRoots} />
        </>
      )}
    </Stack>
  );
}
