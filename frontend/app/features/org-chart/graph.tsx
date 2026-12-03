import { Button, Paper, Typography } from "@mui/material";
import {
  CanvasEvent,
  Graph,
  GraphEvent,
  NodeEvent,
  type GraphData,
  type IElementEvent,
} from "@antv/g6";
import { useEffect, useRef, useState, type ReactElement } from "react";

import type { LoadOrgChartResult } from "./api";
import {
  ORG_CHART_DETAIL_ZOOM,
  ORG_CHART_FIT_PADDING,
  ORG_CHART_MAX_INITIAL_ZOOM,
  ORG_CHART_NODE_GAP,
  ORG_CHART_NODE_HEIGHT,
  ORG_CHART_NODE_WIDTH,
  ORG_CHART_RANK_GAP,
  ORG_CHART_SYNTHETIC_ROOT_ID,
  ORG_CHART_ZOOM_RANGE,
  flattenOrgChart,
  mergeDirectReports,
  type OrgChartEmployeeNodeData,
  type OrgChartVacantNodeData,
  type OrgChartGraphNode,
  type OrgChartInitialExpansion,
  type PositionTreeNode,
} from "./model";
import {
  ORG_CHART_EMPLOYEE_NODE_STYLE,
  ORG_CHART_EMPLOYEE_NODE_TYPE,
  type ToggleReports,
} from "./graph-node";

type OrgChartGraphProps = {
  readOnly?: boolean;
  annotations?: Readonly<Record<string, string>>;
  roots: PositionTreeNode[];
  focusedUserId?: string | null;
  focusedPositionId?: string | null;
  focusRequest?: number;
  initialExpansion?: OrgChartInitialExpansion;
  loadReports?: (managerId: string, signal: AbortSignal) => Promise<LoadOrgChartResult>;
  onEditPosition?: (positionId: string) => void;
  onViewProfile?: (personId: string) => void;
  onRenderError: () => void;
  onReportsLoaded?: (reports: PositionTreeNode[], managerPositionId: string) => void;
};

type GraphEventHandler = (event: unknown) => void;

function navigateHistoricalChart(graph: Graph, key: string): Promise<void> | null {
  const directions: Record<string, [number, number]> = {
    ArrowLeft: [-40, 0],
    ArrowRight: [40, 0],
    ArrowUp: [0, -40],
    ArrowDown: [0, 40],
  };
  if (directions[key]) return graph.translateBy(directions[key], false);
  if (key === "0") return graph.fitView({ when: "always" }, false);
  if (key !== "+" && key !== "=" && key !== "-") return null;
  const zoom = graph.getZoom() + (key === "-" ? -0.1 : 0.1);
  return graph.zoomTo(
    Math.max(ORG_CHART_ZOOM_RANGE[0], Math.min(ORG_CHART_ZOOM_RANGE[1], zoom)),
    false,
  );
}

function employeeData(
  node: OrgChartGraphNode,
): OrgChartEmployeeNodeData | OrgChartVacantNodeData | null {
  return node.data.kind !== "synthetic" ? node.data : null;
}

function findUserPosition(nodes: PositionTreeNode[], personId: string | null): string | null {
  if (personId === null) return null;
  for (const node of nodes) {
    if (node.occupant?.id === personId) return node.id;
    const nested = findUserPosition(node.reports, personId);
    if (nested !== null) return nested;
  }
  return null;
}

function profileAtPosition(
  nodes: PositionTreeNode[],
  positionId: string | null,
): { fullName: string; personId: string } | null {
  if (positionId === null) return null;
  for (const node of nodes) {
    if (node.id === positionId) {
      return node.occupant === null
        ? null
        : { fullName: node.occupant.fullName, personId: node.occupant.id };
    }
    const nested = profileAtPosition(node.reports, positionId);
    if (nested !== null) return nested;
  }
  return null;
}

// eslint-disable-next-line max-lines-per-function -- legacy complexity debt
export function OrgChartGraph({
  readOnly = false,
  annotations,
  roots,
  focusedUserId,
  focusedPositionId,
  focusRequest,
  initialExpansion = "progressive",
  loadReports,
  onEditPosition,
  onViewProfile,
  onRenderError,
  onReportsLoaded,
}: OrgChartGraphProps): ReactElement {
  const viewportRef = useRef<HTMLDivElement>(null);
  const focusCurrent = useRef<(() => void) | null>(null);
  const focusId = focusedPositionId ?? findUserPosition(roots, focusedUserId ?? null);
  const [selection, setSelection] = useState<{
    focusedPositionId?: string | null;
    focusedUserId?: string | null;
    positionId: string | null;
    roots: PositionTreeNode[];
  } | null>(null);
  const selectedPositionId =
    selection?.roots === roots &&
    selection.focusedPositionId === focusedPositionId &&
    selection.focusedUserId === focusedUserId
      ? selection.positionId
      : focusId;
  const selectedProfile = profileAtPosition(roots, selectedPositionId);

  // eslint-disable-next-line max-lines-per-function -- legacy complexity debt
  useEffect(() => {
    const viewport = viewportRef.current;
    if (!viewport) {
      return;
    }

    let graph: Graph | null = null;
    let observer: ResizeObserver | null = null;
    let active = true;
    let rendered = false;
    let resizeScheduled = false;
    let fitted = false;
    let userNavigated = false;
    let selectedId: string | null = focusId;
    let generation = 0;
    let reportOperation = Promise.resolve();
    let reportAbortController: AbortController | null = null;
    const listeners: Array<[string, GraphEventHandler]> = [];

    viewport.style.visibility = "hidden";

    const revealViewportIfCurrent = (currentGeneration: number): void => {
      if (active && currentGeneration === generation) {
        viewport.style.visibility = "visible";
      }
    };

    const failIfCurrent = (currentGeneration: number): void => {
      if (active && currentGeneration === generation) {
        onRenderError();
      }
    };
    focusCurrent.current = () => {
      if (active && rendered && graph && focusId !== null) {
        const currentGeneration = generation;
        void graph.focusElement(focusId, false).catch(() => failIfCurrent(currentGeneration));
      }
    };

    try {
      if (focusedUserId != null && (focusId === null || focusedPositionId != null)) {
        throw new Error("Org chart user focus is missing or contradictory");
      }
      const model = flattenOrgChart(roots, focusId, initialExpansion);
      const employeeNodes = model.nodes.filter((node) => node.data.kind !== "synthetic");
      const employeeIds = new Set(employeeNodes.map((node) => node.id));
      const initiallyCollapsedNodes = [
        ...employeeNodes.filter((node) => node.style?.collapsed),
      ].sort((left, right) => {
        const leftData = employeeData(left);
        const rightData = employeeData(right);
        return (rightData?.depth ?? 0) - (leftData?.depth ?? 0);
      });
      const collapsedIds = new Set(initiallyCollapsedNodes.map((node) => node.id));
      let graphData = {
        ...model,
        nodes: model.nodes.map((node) =>
          node.data.kind !== "synthetic"
            ? { ...node, style: { ...node.style, collapsed: false } }
            : node,
        ),
      };

      const visibleElementIds = (): Set<string> => {
        const visible = new Set<string>();
        const nodesById = new Map(graphData.nodes.map((node) => [node.id, node]));
        const visit = (id: string): void => {
          const node = nodesById.get(id);
          if (!node || visible.has(id)) {
            return;
          }
          visible.add(id);
          if (collapsedIds.has(id)) {
            return;
          }
          node.children.forEach(visit);
        };
        visit(ORG_CHART_SYNTHETIC_ROOT_ID);
        for (const edge of graphData.edges) {
          if (visible.has(edge.source) && visible.has(edge.target)) {
            visible.add(edge.id);
          }
        }
        return visible;
      };

      const syncVisibility = async (currentGeneration: number): Promise<void> => {
        if (!active || currentGeneration !== generation || !graph) {
          return;
        }
        const currentGraph = graph;
        const visible = visibleElementIds();
        const allIds = [
          ...graphData.nodes.map((node) => node.id),
          ...graphData.edges.map((edge) => edge.id),
        ];
        const hiddenIds = allIds.filter((id) => !visible.has(id));
        const visibleIds = allIds.filter((id) => visible.has(id));
        if (hiddenIds.length > 0) {
          await currentGraph.hideElement(hiddenIds, false);
          if (!active || currentGeneration !== generation) {
            return;
          }
        }
        if (visibleIds.length > 0) {
          await currentGraph.showElement(visibleIds, false);
          if (!active || currentGeneration !== generation) {
            return;
          }
        }
        await currentGraph.layout();
      };

      const applyDetailStates = (): void => {
        if (!active || !graph || !rendered) {
          return;
        }
        const currentGeneration = generation;
        const showAllDetails = graph.getZoom() >= ORG_CHART_DETAIL_ZOOM;
        const visible = visibleElementIds();
        const states = Object.fromEntries(
          [...employeeIds]
            .filter((id) => visible.has(id))
            .map((id) => {
              const selected = id === selectedId;
              return [
                id,
                [
                  ...(selected ? ["selected"] : []),
                  ...(showAllDetails || selected ? ["detailed"] : []),
                ],
              ];
            }),
        );
        void graph.setElementState(states, false).catch(() => failIfCurrent(currentGeneration));
      };

      const toggleReports: ToggleReports = (id, event): void => {
        event.stopPropagation();
        const currentGeneration = generation;
        reportOperation = reportOperation
          .then(
            // eslint-disable-next-line complexity -- legacy complexity debt
            async () => {
              if (!active || currentGeneration !== generation || !graph) {
                return;
              }
              const currentGraph = graph;
              viewport.style.visibility = "hidden";
              try {
                const collapsed = collapsedIds.has(id);
                if (collapsed) {
                  const manager = graphData.nodes.find((node) => node.id === id);
                  const data = manager ? employeeData(manager) : null;
                  if (!manager || !data) {
                    throw new Error(`Org chart manager is missing: ${id}`);
                  }
                  if (manager.children.length < data.reportCount && loadReports) {
                    const controller = new AbortController();
                    reportAbortController = controller;
                    let result: LoadOrgChartResult;
                    try {
                      result = await loadReports(id, controller.signal);
                    } finally {
                      // eslint-disable-next-line max-depth -- legacy complexity debt
                      if (reportAbortController === controller) {
                        reportAbortController = null;
                      }
                    }
                    if (!active || currentGeneration !== generation) {
                      return;
                    }
                    if (result.status !== "success") {
                      throw new Error(`Unable to load reports for manager: ${id}`);
                    }

                    const merged = mergeDirectReports(graphData, id, result.roots);
                    for (const report of result.roots) {
                      employeeIds.add(report.id);
                      // eslint-disable-next-line max-depth -- legacy complexity debt
                      if (report.reportCount > 0) {
                        collapsedIds.add(report.id);
                      }
                    }
                    graphData = {
                      ...merged,
                      nodes: merged.nodes.map((node) =>
                        node.data.kind !== "synthetic"
                          ? {
                              ...node,
                              style: { ...node.style, collapsed: collapsedIds.has(node.id) },
                            }
                          : node,
                      ),
                    };
                    currentGraph.setData(graphData as unknown as GraphData);
                    await currentGraph.draw();
                    if (!active || currentGeneration !== generation) {
                      return;
                    }
                    onReportsLoaded?.(result.roots, id);
                    if (result.roots.length === 0) {
                      collapsedIds.delete(id);
                      await syncVisibility(currentGeneration);
                      applyDetailStates();
                      return;
                    }
                  }
                  await currentGraph.expandElement(id, { animation: false });
                } else {
                  await currentGraph.collapseElement(id, { animation: false });
                }
                if (!active || currentGeneration !== generation) {
                  return;
                }
                if (collapsed) {
                  collapsedIds.delete(id);
                } else {
                  collapsedIds.add(id);
                }
                await syncVisibility(currentGeneration);
                applyDetailStates();
              } finally {
                revealViewportIfCurrent(currentGeneration);
              }
            },
          )
          .catch(() => failIfCurrent(currentGeneration));
      };

      graph = new Graph({
        container: viewport,
        data: graphData as unknown as GraphData,
        padding: ORG_CHART_FIT_PADDING,
        zoomRange: ORG_CHART_ZOOM_RANGE,
        animation: false,
        behaviors: ["drag-canvas", "zoom-canvas", "optimize-viewport-transform"],
        layout: {
          type: "compact-box",
          direction: "TB",
          getWidth: (datum: { id: string }) =>
            datum.id === ORG_CHART_SYNTHETIC_ROOT_ID ? 1 : ORG_CHART_NODE_WIDTH,
          getHeight: (datum: { id: string }) =>
            datum.id === ORG_CHART_SYNTHETIC_ROOT_ID ? 1 : ORG_CHART_NODE_HEIGHT,
          getHGap: (datum: { id: string }) =>
            datum.id === ORG_CHART_SYNTHETIC_ROOT_ID ? 0 : ORG_CHART_NODE_GAP,
          getVGap: (datum: { id: string }) =>
            datum.id === ORG_CHART_SYNTHETIC_ROOT_ID ? 0 : ORG_CHART_RANK_GAP,
        },
        node: {
          type: (datum) =>
            datum.id === ORG_CHART_SYNTHETIC_ROOT_ID ? "rect" : ORG_CHART_EMPLOYEE_NODE_TYPE,
          // eslint-disable-next-line complexity -- discriminated chart states map to G6 shape styles
          style: (datum) => {
            const node = datum as unknown as OrgChartGraphNode;
            const data = employeeData(node);
            if (!data) {
              return {
                size: [1, 1],
                opacity: 0,
                pointerEvents: "none",
                label: false,
                icon: false,
                port: false,
              };
            }
            return {
              ...ORG_CHART_EMPLOYEE_NODE_STYLE,
              historyAnnotation: annotations?.[node.id],
              ...(annotations?.[node.id] ? { lineWidth: 3, shadowColor: "#3157d5" } : {}),
              employeeId: node.id,
              personId: data.kind === "employee" ? data.id : undefined,
              vacant: data.kind === "vacant",
              fullName: data.kind === "employee" ? data.fullName : "Vacant",
              email: data.kind === "employee" ? (data.email ?? "") : "",
              supplierName: data.kind === "employee" ? (data.supplierName ?? "") : "",
              contractor: data.kind === "employee" && Boolean(data.supplierName),
              jobRoleName: data.jobRoleName ?? "",
              reportCount: data.reportCount,
              textColour: data.textColour,
              fill: data.cardColour,
              stroke: data.kind === "vacant" ? data.textColour : "rgba(49, 87, 213, 0.28)",
              collapsed: node.style?.collapsed ?? false,
              detailed: false,
              selected: false,
              onEditPosition:
                !readOnly && onEditPosition ? () => onEditPosition(node.id) : undefined,
              onViewProfile:
                !readOnly && data.kind === "employee" && onViewProfile
                  ? () => onViewProfile(data.id)
                  : undefined,
              lineDash: data.kind === "vacant" ? [6, 4] : undefined,
              onToggleReports: toggleReports,
            };
          },
          state: {
            selected: { selected: true, lineWidth: 3, stroke: "#3157d5" },
            detailed: { detailed: true },
          },
        },
        edge: {
          type: "polyline",
          style: (datum) =>
            datum.data?.synthetic
              ? { opacity: 0, pointerEvents: "none" }
              : { stroke: "#98a2b8", lineWidth: 1.5, radius: 8 },
        },
      });

      const addListener = (event: string, handler: GraphEventHandler): void => {
        listeners.push([event, handler]);
        graph?.on(event, handler);
      };
      const navigate = (event: KeyboardEvent): void => {
        if (!readOnly || !graph || !rendered) return;
        const navigation = navigateHistoricalChart(graph, event.key);
        if (!navigation) return;
        event.preventDefault();
        userNavigated = true;
        void navigation.catch(() => failIfCurrent(generation));
      };
      viewport.addEventListener("keydown", navigate);

      addListener(NodeEvent.CLICK, (event) => {
        selectedId = String((event as IElementEvent).target.id);
        setSelection({ focusedPositionId, focusedUserId, positionId: selectedId, roots });
        applyDetailStates();
      });
      addListener(CanvasEvent.CLICK, () => {
        selectedId = null;
        setSelection({ focusedPositionId, focusedUserId, positionId: null, roots });
        applyDetailStates();
      });
      addListener(GraphEvent.AFTER_TRANSFORM, applyDetailStates);
      addListener(CanvasEvent.DRAG_START, () => {
        userNavigated = true;
      });
      addListener(CanvasEvent.WHEEL, () => {
        userNavigated = true;
      });

      const resize = (): void => {
        resizeScheduled = false;
        if (!active || !graph) {
          return;
        }
        const width = viewport.clientWidth;
        const height = viewport.clientHeight;
        if (width <= 0 || height <= 0) {
          return;
        }
        graph.resize(width, height);
        if (!rendered || fitted || userNavigated) {
          return;
        }
        fitted = true;
        const currentGeneration = generation;
        const currentGraph = graph;
        void currentGraph
          .fitView({ when: "always" }, false)
          .then(async () => {
            if (!active || currentGeneration !== generation || userNavigated) {
              return;
            }
            if (currentGraph.getZoom() > ORG_CHART_MAX_INITIAL_ZOOM) {
              await currentGraph.zoomTo(ORG_CHART_MAX_INITIAL_ZOOM, false);
            }
            if (!active || currentGeneration !== generation || userNavigated) {
              return;
            }
            if (focusId != null) {
              // fitView respects minZoom, so a deep path can still put the focus offscreen.
              const { min, max } = currentGraph.getElementRenderBounds(focusId);
              const [left, top] = currentGraph.getViewportByCanvas([min[0], min[1]]);
              const [right, bottom] = currentGraph.getViewportByCanvas([max[0], max[1]]);
              if (
                left < 0 ||
                top < 0 ||
                right > viewport.clientWidth ||
                bottom > viewport.clientHeight
              ) {
                await currentGraph.focusElement(focusId, false);
              }
            }
            if (active && currentGeneration === generation) {
              applyDetailStates();
            }
          })
          .catch(() => failIfCurrent(currentGeneration));
      };

      const scheduleResize = (): void => {
        if (resizeScheduled) {
          return;
        }
        resizeScheduled = true;
        queueMicrotask(resize);
      };

      if (typeof ResizeObserver === "undefined") {
        window.addEventListener("resize", scheduleResize);
        scheduleResize();
      } else {
        observer = new ResizeObserver(scheduleResize);
        observer.observe(viewport);
      }

      const currentGeneration = generation;
      void graph
        .render()
        .then(async () => {
          if (!active || currentGeneration !== generation) {
            return;
          }
          for (const node of initiallyCollapsedNodes) {
            if (!active || currentGeneration !== generation || !graph) {
              return;
            }
            await graph.collapseElement(node.id, { animation: false });
          }
          if (!active || currentGeneration !== generation) {
            return;
          }
          await syncVisibility(currentGeneration);
          if (!active || currentGeneration !== generation) {
            return;
          }
          rendered = true;
          scheduleResize();
          applyDetailStates();
          revealViewportIfCurrent(currentGeneration);
        })
        .catch(() => failIfCurrent(currentGeneration));

      return () => {
        active = false;
        focusCurrent.current = null;
        generation += 1;
        reportAbortController?.abort();
        viewport.removeEventListener("keydown", navigate);
        observer?.disconnect();
        window.removeEventListener("resize", scheduleResize);
        for (const [event, handler] of listeners) {
          graph?.off(event, handler);
        }
        graph?.destroy();
      };
    } catch {
      onRenderError();
      return;
    }
  }, [
    readOnly,
    annotations,
    focusedPositionId,
    focusedUserId,
    focusId,
    initialExpansion,
    loadReports,
    onEditPosition,
    onRenderError,
    onReportsLoaded,
    onViewProfile,
    roots,
  ]);
  useEffect(() => {
    if (focusRequest !== undefined) focusCurrent.current?.();
  }, [focusRequest]);

  return (
    <Paper
      aria-label="Organisation reporting forest"
      elevation={0}
      role="region"
      sx={{
        height: { xs: 480, md: 640 },
        overflow: "hidden",
        border: "1px solid",
        borderColor: "divider",
        bgcolor: "rgba(246, 248, 252, 0.72)",
        position: "relative",
      }}
    >
      <Typography
        component="p"
        sx={{
          position: "absolute",
          width: 1,
          height: 1,
          p: 0,
          m: -1,
          overflow: "hidden",
          clip: "rect(0 0 0 0)",
          whiteSpace: "nowrap",
          border: 0,
        }}
      >
        Drag to pan and scroll to zoom. Select a position to show details and use a manager’s report
        control to expand or collapse one level.
      </Typography>
      {!readOnly && selectedProfile !== null && onViewProfile && (
        <Button
          aria-label={`View profile for ${selectedProfile.fullName}`}
          onClick={() => onViewProfile(selectedProfile.personId)}
          size="small"
          sx={{ position: "absolute", right: 16, top: 16, zIndex: 1 }}
          type="button"
          variant="contained"
        >
          View profile
        </Button>
      )}
      <div
        ref={viewportRef}
        role={readOnly ? "img" : undefined}
        aria-label={
          readOnly
            ? "Historical organisation chart. Arrow keys pan, plus and minus zoom, zero fits."
            : undefined
        }
        tabIndex={readOnly ? 0 : undefined}
        style={{ height: "100%", width: "100%" }}
      />
    </Paper>
  );
}
