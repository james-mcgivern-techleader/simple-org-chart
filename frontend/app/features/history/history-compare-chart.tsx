import { Alert, Box, Button, Stack, TextField, Typography } from "@mui/material";
import { useCallback, useMemo, useState } from "react";
import type { HistoricalOrgChart, HistoryCompare as Comparison } from "./model";
import { OrgChartGraph } from "../org-chart/graph";
import { projectHistoricalChart, historicalPositionDetails } from "./history-chart-model";
export { projectHistoricalChart } from "./history-chart-model";
import { HistoryDiffRow } from "./history-non-structural-diff";

type Side = "previous" | "new";
type PanelProps = {
  side: Side;
  chart: HistoricalOrgChart;
  comparison: Comparison;
  selected: string | null;
  focusId: string | null;
  focusRequest: number;
  onMatch: (side: Side, id: string) => void;
  onSelect: (side: Side, id: string) => void;
  buttons: Map<string, HTMLButtonElement>;
};
function ChartPanel({
  side,
  chart,
  comparison,
  selected,
  focusId,
  focusRequest,
  onMatch,
  onSelect,
  buttons,
}: PanelProps) {
  const [failed, setFailed] = useState(false);
  const onRenderError = useCallback(() => setFailed(true), []);
  const roots = useMemo(() => projectHistoricalChart(chart), [chart]);
  const other = side === "previous" ? comparison.toChart : comparison.fromChart;
  const annotations = useMemo(() => {
    const otherIds = new Set(other.nodes.map((node) => node.id));
    const changed = new Set(comparison.diff.changedNodeIds);
    return Object.fromEntries(
      chart.nodes.map((node) => [
        node.id,
        !otherIds.has(node.id)
          ? side === "previous"
            ? "Removed"
            : "Added"
          : changed.has(node.id)
            ? "Changed"
            : "",
      ]),
    );
  }, [chart, comparison.diff.changedNodeIds, other, side]);
  const [query, setQuery] = useState("");
  const [page, setPage] = useState(0);
  const effectiveQuery = selected ? "" : query;
  const nodes = useMemo(() => historicalPositionDetails(chart), [chart]);
  const filtered = nodes.filter((item) =>
    item.description.toLowerCase().includes(effectiveQuery.toLowerCase()),
  );
  const selectedIndex = filtered.findIndex((item) => item.node.id === selected);
  const currentPage =
    selectedIndex >= 0
      ? Math.floor(selectedIndex / 100)
      : Math.min(page, Math.max(0, Math.ceil(filtered.length / 100) - 1));
  const heading = side === "previous" ? "Previous" : "New";
  return (
    <Stack
      component="section"
      role="region"
      aria-label={`${heading} organisation`}
      spacing={2}
      sx={{ minWidth: 0 }}
    >
      <Typography variant="h3">{heading} organisation</Typography>
      <Typography>
        {chart.nodes.length} positions · {chart.people.length} people · {chart.rootIds.length} roots
      </Typography>
      {failed ? (
        <Alert severity="warning">
          The visual chart could not be rendered. All positions remain available below.
        </Alert>
      ) : (
        <OrgChartGraph
          roots={roots}
          focusedPositionId={chart.nodes.some((node) => node.id === focusId) ? focusId : null}
          focusRequest={focusRequest}
          initialExpansion="all"
          readOnly
          annotations={annotations}
          onRenderError={onRenderError}
        />
      )}
      <Typography variant="h4">{heading} position details</Typography>
      <TextField
        label={`Search ${side} positions`}
        value={effectiveQuery}
        onChange={(event) => {
          onMatch(side, "");
          setQuery(event.target.value);
          setPage(0);
        }}
      />
      <Typography role="status">
        {filtered.length === 0
          ? "No positions"
          : `Positions ${currentPage * 100 + 1}–${Math.min((currentPage + 1) * 100, filtered.length)} of ${filtered.length}`}
      </Typography>
      <ul>
        {filtered.slice(currentPage * 100, (currentPage + 1) * 100).map(({ node, description }) => (
          <li key={node.id} data-position-id={node.id}>
            <Typography sx={{ fontWeight: 600 }}>
              {annotations[node.id] &&
                `${annotations[node.id] === "Added" ? "+" : annotations[node.id] === "Removed" ? "−" : "Δ"} ${annotations[node.id]} · `}
              {description}
            </Typography>
            <Button
              aria-label={`Focus position: ${description} in ${side} chart`}
              onClick={() => onSelect(side, node.id)}
            >
              Focus position
            </Button>
            <Button
              aria-label={`Find matching position: ${description} in ${side === "previous" ? "new" : "previous"} chart`}
              ref={(element) => {
                const key = `${side}:${node.id}`;
                if (element) buttons.set(key, element);
                else buttons.delete(key);
              }}
              disabled={!other.nodes.some((value) => value.id === node.id)}
              onClick={() => onMatch(side === "previous" ? "new" : "previous", node.id)}
            >
              Find matching position in {side === "previous" ? "new" : "previous"} chart
            </Button>
          </li>
        ))}
      </ul>
      <Stack direction="row">
        <Button
          disabled={currentPage === 0}
          onClick={() => {
            onMatch(side, "");
            setPage(currentPage - 1);
          }}
        >
          Previous positions
        </Button>
        <Button
          disabled={(currentPage + 1) * 100 >= filtered.length}
          onClick={() => {
            onMatch(side, "");
            setPage(currentPage + 1);
          }}
        >
          Next positions
        </Button>
      </Stack>
      <UnassignedPeople chart={chart} />
    </Stack>
  );
}
function UnassignedPeople({ chart }: { chart: HistoricalOrgChart }) {
  const [page, setPage] = useState(0);
  const people = chart.people.filter((person) => person.positionId === null);
  return (
    <details>
      <summary>People without a position ({people.length})</summary>
      <ul>
        {people.slice(page * 100, (page + 1) * 100).map((person) => (
          <li key={person.id}>
            {person.fullName} · {person.email}
          </li>
        ))}
      </ul>
      <Button disabled={page === 0} onClick={() => setPage(page - 1)}>
        Previous people
      </Button>
      <Button disabled={(page + 1) * 100 >= people.length} onClick={() => setPage(page + 1)}>
        Next people
      </Button>
    </details>
  );
}
export type HistoryCompareChartProps = { comparison: Comparison };
export function HistoryCompareChart({ comparison }: HistoryCompareChartProps) {
  const [buttons] = useState(() => new Map<string, HTMLButtonElement>());
  const [selection, setSelection] = useState<{ side: Side; id: string } | null>(null);
  const [focusRequest, setFocusRequest] = useState(0);
  const [structuralPage, setStructuralPage] = useState(0);
  const structural = useMemo(
    () => comparison.diff.changes.filter((change) => change.structural),
    [comparison.diff.changes],
  );
  function match(side: Side, id: string) {
    setFocusRequest((value) => value + 1);
    setSelection({ side, id });
    // React commits the matching page before the next frame, including across pages.
    requestAnimationFrame(() => buttons.get(`${side}:${id}`)?.focus());
    buttons.get(`${side}:${id}`)?.focus();
  }
  return (
    <Stack spacing={3}>
      <Typography>
        Legend: + Added · − Removed · Δ Changed. Matching positions share the same identity. Use the
        position controls to navigate between charts.
      </Typography>
      <Typography role="status">
        {comparison.diff.changedNodeIds.length} positions affected; {structural.length} structural
        differences.
      </Typography>
      <Box
        sx={{
          display: "grid",
          gridTemplateColumns: { xs: "minmax(0, 1fr)", lg: "repeat(2, minmax(0, 1fr))" },
          gap: 3,
        }}
      >
        {(["previous", "new"] as const).map((side) => (
          <ChartPanel
            key={side}
            side={side}
            chart={side === "previous" ? comparison.fromChart : comparison.toChart}
            comparison={comparison}
            selected={selection?.side === side ? selection.id : null}
            focusId={selection?.id || null}
            focusRequest={focusRequest}
            onMatch={match}
            onSelect={(side, id) => {
              setSelection({ side, id });
              setFocusRequest((value) => value + 1);
            }}
            buttons={buttons}
          />
        ))}
      </Box>
      <section aria-label="Structural changes">
        <Typography variant="h3">Structural changes</Typography>
        {structural.length === 0 ? (
          <Typography>No structural changes.</Typography>
        ) : (
          <>
            <ul>
              {structural.slice(structuralPage * 100, (structuralPage + 1) * 100).map((change) => (
                <HistoryDiffRow key={change.id} change={change} />
              ))}
            </ul>
            <Button
              disabled={structuralPage === 0}
              onClick={() => setStructuralPage(structuralPage - 1)}
            >
              Previous structural changes
            </Button>
            <Button
              disabled={(structuralPage + 1) * 100 >= structural.length}
              onClick={() => setStructuralPage(structuralPage + 1)}
            >
              Next structural changes
            </Button>
          </>
        )}
      </section>
    </Stack>
  );
}
