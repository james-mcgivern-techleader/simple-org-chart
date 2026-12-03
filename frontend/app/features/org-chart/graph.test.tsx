import { act, fireEvent, render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import hierarchy, { type CompactBoxOptions, type HierarchyData } from "@antv/hierarchy";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

import { ORG_CHART_DETAIL_ZOOM, ORG_CHART_NODE_HEIGHT, type PositionTreeNode } from "./model";

type GraphHandler = (event: unknown) => void;
type RenderBounds = { min: [number, number, number]; max: [number, number, number] };

const g6 = vi.hoisted(() => {
  const instances: FakeGraph[] = [];
  const registrationCalls: unknown[][] = [];
  const register = (...args: unknown[]): void => {
    registrationCalls.push(args);
  };
  let constructorError: Error | null = null;
  let nextRender: Promise<void> | null = null;
  let nextHide: Promise<void> | null = null;
  let nextExpand: Promise<void> | null = null;
  let emitTransformDuringRender = false;
  const lifecycle: string[] = [];

  class FakeGraph {
    readonly handlers = new Map<string, Set<GraphHandler>>();
    readonly options: Record<string, unknown>;
    private rendering = false;
    zoom = 0.5;
    readonly render = vi.fn(() => {
      this.rendering = true;
      try {
        if (emitTransformDuringRender) {
          this.emit("aftertransform");
        }
      } catch (error) {
        this.rendering = false;
        return Promise.reject(error);
      }
      return (nextRender ?? Promise.resolve()).finally(() => {
        this.rendering = false;
      });
    });
    readonly resize = vi.fn();
    readonly translateBy = vi.fn(() => Promise.resolve());
    readonly fitView = vi.fn(() => Promise.resolve());
    readonly zoomTo = vi.fn((zoom: number) => {
      this.zoom = zoom;
      return Promise.resolve();
    });
    readonly getElementRenderBounds = vi.fn<(id: string) => RenderBounds>(() => ({
      min: [100, 100, 0],
      max: [360, 224, 0],
    }));
    readonly getViewportByCanvas = vi.fn((point: number[]) => point);
    readonly focusElement = vi.fn<(id: string, animation: boolean) => Promise<void>>(() =>
      Promise.resolve(),
    );
    readonly setElementState = vi.fn((states: Record<string, string[]>) => {
      void states;
      return Promise.resolve();
    });
    readonly collapseElement = vi.fn((id: string) => {
      const node = this.nodeData(id);
      node.style = { ...(node.style as object), collapsed: true };
      return Promise.resolve();
    });
    readonly expandElement = vi.fn((id: string) => {
      return (nextExpand ?? Promise.resolve()).then(() => {
        const node = this.nodeData(id);
        node.style = { ...(node.style as object), collapsed: false };
      });
    });
    readonly destroy = vi.fn(() => lifecycle.push("graph.destroy"));
    readonly getZoom = vi.fn(() => {
      if (this.rendering) {
        throw new Error("viewport unavailable during render");
      }
      return this.zoom;
    });
    readonly getNodeData = vi.fn((id: string) => this.nodeData(id));
    readonly showElement = vi.fn(() => Promise.resolve());
    readonly hideElement = vi.fn(() => nextHide ?? Promise.resolve());
    readonly layout = vi.fn(() => Promise.resolve());
    readonly setData = vi.fn((data: unknown) => {
      this.options.data = data;
    });
    readonly draw = vi.fn(() => Promise.resolve());
    readonly on = vi.fn((event: string, handler: GraphHandler) => {
      const handlers = this.handlers.get(event) ?? new Set<GraphHandler>();
      handlers.add(handler);
      this.handlers.set(event, handlers);
      return this;
    });
    readonly off = vi.fn((event: string, handler: GraphHandler) => {
      this.handlers.get(event)?.delete(handler);
      lifecycle.push(`graph.off:${event}`);
      return this;
    });

    constructor(options: Record<string, unknown>) {
      if (constructorError) {
        throw constructorError;
      }
      this.options = options;
      instances.push(this);
    }

    private nodeData(id: string): Record<string, unknown> {
      const data = this.options.data as { nodes: Array<Record<string, unknown>> };
      const node = data.nodes.find((candidate) => candidate.id === id);
      if (!node) {
        throw new Error(`Unknown node: ${id}`);
      }
      return node;
    }

    emit(event: string, payload: unknown = {}): void {
      for (const handler of this.handlers.get(event) ?? []) {
        handler(payload);
      }
    }
  }

  return {
    FakeGraph,
    instances,
    lifecycle,
    register,
    registrationCalls,
    setConstructorError: (error: Error | null) => {
      constructorError = error;
    },
    setNextRender: (promise: Promise<void> | null) => {
      nextRender = promise;
    },
    setNextHide: (promise: Promise<void> | null) => {
      nextHide = promise;
    },
    setNextExpand: (promise: Promise<void> | null) => {
      nextExpand = promise;
    },
    setEmitTransformDuringRender: (emit: boolean) => {
      emitTransformDuringRender = emit;
    },
  };
});

vi.mock("@antv/g6", () => ({
  CanvasEvent: {
    CLICK: "canvas:click",
    DRAG_START: "canvas:dragstart",
    WHEEL: "canvas:wheel",
  },
  ExtensionCategory: { NODE: "node" },
  Graph: g6.FakeGraph,
  GraphEvent: { AFTER_TRANSFORM: "aftertransform" },
  NodeEvent: { CLICK: "node:click" },
  Rect: class {},
  register: g6.register,
}));

import { OrgChartGraph } from "./graph";

class ResizeObserverFake {
  static instances: ResizeObserverFake[] = [];

  readonly disconnect = vi.fn(() => g6.lifecycle.push("observer.disconnect"));
  readonly observe = vi.fn();

  constructor(private readonly callback: ResizeObserverCallback) {
    ResizeObserverFake.instances.push(this);
  }

  notify(): void {
    this.callback([], this as unknown as ResizeObserver);
  }
}

const roots: PositionTreeNode[] = [
  {
    id: "root-1",
    occupancy: "OCCUPIED",
    occupant: {
      id: "root-1",
      fullName: "Grace Hopper",
      email: "grace@example.com",
      supplierName: "External Partners Ltd",
    },
    managerPositionId: null,
    team: { id: "team-1", name: "Platform", colour: "#123456" },
    jobRole: { id: "role-1", name: "Director" },
    reportCount: 1,
    reports: [
      {
        id: "depth-1",
        occupancy: "OCCUPIED",
        occupant: {
          id: "depth-1",
          fullName: "Margaret Hamilton",
          email: "margaret@example.com",
          supplierName: null,
        },
        managerPositionId: "root-1",
        team: null,
        jobRole: { id: "role-2", name: "Lead" },
        reportCount: 1,
        reports: [
          {
            id: "depth-2",
            occupancy: "OCCUPIED",
            occupant: {
              id: "depth-2",
              fullName: "Katherine Johnson",
              email: "katherine@example.com",
              supplierName: null,
            },
            managerPositionId: "depth-1",
            team: null,
            jobRole: { id: "20000000-0000-0000-0000-000000000001", name: "Engineer" },
            reportCount: 1,
            reports: [
              {
                id: "depth-3",
                occupancy: "OCCUPIED",
                occupant: {
                  id: "depth-3",
                  fullName: "Mary Jackson",
                  email: "mary@example.com",
                  supplierName: null,
                },
                managerPositionId: "depth-2",
                team: null,
                jobRole: { id: "20000000-0000-0000-0000-000000000001", name: "Engineer" },
                reportCount: 0,
                reports: [],
              },
            ],
          },
        ],
      },
    ],
  },
  {
    id: "root-2",
    occupancy: "OCCUPIED",
    occupant: {
      id: "root-2",
      fullName: "Dorothy Vaughan",
      email: "dorothy@example.com",
      supplierName: null,
    },
    managerPositionId: null,
    team: null,
    jobRole: { id: "20000000-0000-0000-0000-000000000001", name: "Engineer" },
    reportCount: 0,
    reports: [],
  },
];

function latestGraph(): InstanceType<typeof g6.FakeGraph> {
  const graph = g6.instances.at(-1);
  if (!graph) {
    throw new Error("Expected a G6 graph instance");
  }
  return graph;
}

function graphData(graph: InstanceType<typeof g6.FakeGraph>): {
  nodes: Array<Record<string, unknown>>;
  edges: Array<Record<string, unknown>>;
} {
  return graph.options.data as {
    nodes: Array<Record<string, unknown>>;
    edges: Array<Record<string, unknown>>;
  };
}

function simulateViewportGeometry(graph: InstanceType<typeof g6.FakeGraph>) {
  const { nodes } = graphData(graph);
  const options = graph.options.layout as CompactBoxOptions;
  const nodeById = new Map(nodes.map((node) => [node.id, node]));
  const treeNode = (id: string): HierarchyData => ({
    id,
    children: (nodeById.get(id)!.children as string[]).map(treeNode),
  });
  const tree = hierarchy.compactBox(treeNode(String(nodes[0].id)), options);
  const boundsById = new Map<string, RenderBounds>();
  tree.eachNode((node) => {
    const x = node.x + node.hgap;
    const y = node.y + node.vgap;
    boundsById.set(node.id, {
      min: [x, y, 0],
      max: [x + options.getWidth!(node.data), y + options.getHeight!(node.data), 0],
    });
  });
  let width = 0;
  let height = 0;
  let offset = [0, 0];
  const bounds = [...boundsById.values()];
  const min = [
    Math.min(...bounds.map(({ min }) => min[0])),
    Math.min(...bounds.map(({ min }) => min[1])),
  ];
  const max = [
    Math.max(...bounds.map(({ max }) => max[0])),
    Math.max(...bounds.map(({ max }) => max[1])),
  ];
  const centerOn = (x: number, y: number) => {
    offset = [width / 2 - x * graph.zoom, height / 2 - y * graph.zoom];
  };
  graph.resize.mockImplementation((nextWidth: number, nextHeight: number) => {
    width = nextWidth;
    height = nextHeight;
  });
  graph.fitView.mockImplementation(async () => {
    const padding = graph.options.padding as number;
    const [minZoom, maxZoom] = graph.options.zoomRange as [number, number];
    graph.zoom = Math.max(
      minZoom,
      Math.min(
        maxZoom,
        (width - 2 * padding) / (max[0] - min[0]),
        (height - 2 * padding) / (max[1] - min[1]),
      ),
    );
    centerOn((min[0] + max[0]) / 2, (min[1] + max[1]) / 2);
  });
  graph.getElementRenderBounds.mockImplementation((id) => boundsById.get(id)!);
  graph.getViewportByCanvas.mockImplementation(([x, y]) => [
    x * graph.zoom + offset[0],
    y * graph.zoom + offset[1],
  ]);
  graph.focusElement.mockImplementation(async (id) => {
    const { min, max } = boundsById.get(id)!;
    centerOn((min[0] + max[0]) / 2, (min[1] + max[1]) / 2);
  });
  return {
    panBy: (x: number, y: number) => {
      offset = [offset[0] + x, offset[1] + y];
    },
    boundsInViewport: (id: string) => {
      const { min, max } = boundsById.get(id)!;
      return { min: graph.getViewportByCanvas(min), max: graph.getViewportByCanvas(max) };
    },
  };
}

function deepChain(depth: number): PositionTreeNode[] {
  let reports: PositionTreeNode[] = [];
  for (let index = depth; index >= 0; index -= 1) {
    reports = [
      {
        id: `employee-${index}`,
        occupancy: "OCCUPIED",
        occupant: {
          id: `employee-${index}`,
          fullName: `Employee ${index}`,
          email: `employee-${index}@example.com`,
          supplierName: null,
        },
        managerPositionId: index === 0 ? null : `employee-${index - 1}`,
        team: null,
        jobRole: { id: "20000000-0000-0000-0000-000000000001", name: "Engineer" },
        reportCount: reports.length,
        reports,
      },
    ];
  }
  return reports;
}

const shallowRoots: PositionTreeNode[] = [
  {
    ...roots[0]!,
    reports: [{ ...roots[0]!.reports[0]!, reports: [], reportCount: 1 }],
  },
];

function toggleReports(graph: InstanceType<typeof g6.FakeGraph>, id: string): void {
  const nodeOptions = graph.options.node as {
    style: (datum: Record<string, unknown>) => {
      onToggleReports?: (employeeId: string, event: { stopPropagation: () => void }) => void;
    };
  };
  const node = graphData(graph).nodes.find((candidate) => candidate.id === id);
  if (!node) throw new Error(`Missing test node: ${id}`);
  nodeOptions.style(node).onToggleReports?.(id, { stopPropagation: vi.fn() });
}

describe("OrgChartGraph", () => {
  it("recentres a repeated explicit focus request after keyboard panning", async () => {
    const roots = deepChain(2);
    const onRenderError = vi.fn();
    const props = {
      roots,
      readOnly: true,
      initialExpansion: "all" as const,
      focusedPositionId: roots[0].id,
      onRenderError,
    };
    const view = render(<OrgChartGraph {...props} focusRequest={1} />);
    await waitFor(() => expect(latestGraph().render).toHaveBeenCalled());
    const before = latestGraph();
    await act(async () => {
      fireEvent.keyDown(screen.getByRole("img", { name: /Historical organisation chart/ }), {
        key: "ArrowRight",
      });
    });
    expect(before.translateBy).toHaveBeenCalled();
    before.focusElement.mockClear();
    view.rerender(<OrgChartGraph {...props} focusRequest={2} />);
    await waitFor(() =>
      expect(latestGraph().focusElement).toHaveBeenCalledWith(roots[0].id, false),
    );
    expect(onRenderError).not.toHaveBeenCalled();
    expect(latestGraph()).toBe(before);
  });
  it("allows keyboard pan, zoom and fit for a read-only historical chart", async () => {
    render(
      <OrgChartGraph
        roots={deepChain(2)}
        readOnly
        initialExpansion="all"
        onRenderError={vi.fn()}
      />,
    );
    const viewport = await screen.findByRole("img", { name: /Historical organisation chart/ });
    await waitFor(() => expect(latestGraph().render).toHaveBeenCalled());
    const graph = latestGraph();
    await act(async () => {
      fireEvent.keyDown(viewport, { key: "+" });
    });
    expect(graph.zoomTo).toHaveBeenCalledWith(0.6, false);
    await act(async () => {
      fireEvent.keyDown(viewport, { key: "ArrowRight" });
    });
    expect(graph.translateBy).toHaveBeenCalledWith([40, 0], false);
    await act(async () => {
      fireEvent.keyDown(viewport, { key: "0" });
    });
    expect(graph.fitView).toHaveBeenCalledWith({ when: "always" }, false);
  });
  it("keeps historical annotations visible and suppresses live actions in read-only mode", async () => {
    const historical = deepChain(2);
    render(
      <OrgChartGraph
        roots={historical}
        initialExpansion="all"
        readOnly
        annotations={{ [historical[0].id]: "Changed" }}
        onEditPosition={vi.fn()}
        onViewProfile={vi.fn()}
        onRenderError={vi.fn()}
      />,
    );
    await waitFor(() => expect(latestGraph().render).toHaveBeenCalled());
    const graph = latestGraph();
    const node = graphData(graph).nodes.find((node) => node.id === historical[0].id)!;
    const style = (
      graph.options.node as { style: (node: unknown) => Record<string, unknown> }
    ).style(node);
    expect(style.historyAnnotation).toBe("Changed");
    expect(style.onEditPosition).toBeUndefined();
    expect(style.onViewProfile).toBeUndefined();
    expect(style.lineWidth).toBe(3);
  });
  beforeEach(() => {
    g6.instances.length = 0;
    g6.lifecycle.length = 0;
    g6.setConstructorError(null);
    g6.setNextRender(null);
    g6.setNextHide(null);
    g6.setNextExpand(null);
    g6.setEmitTransformDuringRender(false);
    ResizeObserverFake.instances.length = 0;
    vi.stubGlobal("ResizeObserver", ResizeObserverFake);
    vi.spyOn(HTMLElement.prototype, "clientWidth", "get").mockReturnValue(800);
    vi.spyOn(HTMLElement.prototype, "clientHeight", "get").mockReturnValue(520);
  });

  afterEach(() => {
    vi.restoreAllMocks();
    vi.unstubAllGlobals();
  });

  it("keeps vacant position styling and editing separate from occupied person actions", async () => {
    const vacant: PositionTreeNode = { ...roots[0], occupancy: "VACANT", occupant: null };
    const onEditPosition = vi.fn();
    render(
      <OrgChartGraph
        roots={[vacant]}
        focusedPositionId={vacant.id}
        onEditPosition={onEditPosition}
        onRenderError={vi.fn()}
      />,
    );
    await waitFor(() => expect(latestGraph().render).toHaveBeenCalled());
    const graph = latestGraph();
    const style = (
      graph.options.node as { style: (node: Record<string, unknown>) => Record<string, unknown> }
    ).style(graphData(graph).nodes[1]);
    expect(style).toMatchObject({
      vacant: true,
      fullName: "Vacant",
      jobRoleName: "Director",
      lineDash: [6, 4],
      fill: "#123456",
      textColour: "#ffffff",
    });
    expect(style.onEditUser).toBeUndefined();
    expect(style.onViewProfile).toBeUndefined();
    (style.onEditPosition as () => void)();
    expect(onEditPosition).toHaveBeenCalledWith(vacant.id);
    toggleReports(graph, vacant.id);
    await waitFor(() =>
      expect(graph.collapseElement).toHaveBeenCalledWith(vacant.id, expect.anything()),
    );
  });

  it("maps user focus to the occupant but edits the occupied position", async () => {
    const occupantId = "40000000-0000-0000-0000-000000000001";
    const positionId = "10000000-0000-0000-0000-000000000001";
    const position: PositionTreeNode = {
      ...roots[0],
      id: positionId,
      reports: [],
      reportCount: 0,
      occupancy: "OCCUPIED",
      occupant: { ...roots[0].occupant!, id: occupantId },
    };
    const onEditPosition = vi.fn();
    const onViewProfile = vi.fn();
    render(
      <OrgChartGraph
        roots={[position]}
        focusedUserId={occupantId}
        onEditPosition={onEditPosition}
        onViewProfile={onViewProfile}
        onRenderError={vi.fn()}
      />,
    );
    await waitFor(() => expect(latestGraph().setElementState).toHaveBeenCalled());
    const graph = latestGraph();
    const style = (
      graph.options.node as {
        style: (node: Record<string, unknown>) => {
          onEditPosition?: () => void;
          onViewProfile?: () => void;
          onEditUser?: unknown;
        };
      }
    ).style(graphData(graph).nodes[1]);
    style.onEditPosition?.();
    style.onViewProfile?.();
    expect(onEditPosition).toHaveBeenCalledWith(positionId);
    expect(onViewProfile).toHaveBeenCalledWith(occupantId);
    expect(style.onEditUser).toBeUndefined();
    expect(graphData(graph).nodes[1].id).toBe(positionId);
    expect(graph.setElementState).toHaveBeenCalledWith(
      expect.objectContaining({ [positionId]: expect.arrayContaining(["selected"]) }),
      false,
    );
  });

  it("rejects user focus that only matches a vacant position UUID", async () => {
    const vacant: PositionTreeNode = { ...roots[0], occupancy: "VACANT", occupant: null };
    const onRenderError = vi.fn();
    render(
      <OrgChartGraph roots={[vacant]} focusedUserId={vacant.id} onRenderError={onRenderError} />,
    );
    await waitFor(() => expect(onRenderError).toHaveBeenCalledOnce());
  });

  it("constructs one Canvas graph containing every forest root", async () => {
    render(<OrgChartGraph onRenderError={vi.fn()} roots={roots} />);

    await waitFor(() => expect(g6.instances).toHaveLength(1));
    const data = graphData(latestGraph());
    expect(data.nodes.map((node) => node.id)).toEqual([
      "__simple_org_chart_forest_root__",
      "root-1",
      "depth-1",
      "depth-2",
      "depth-3",
      "root-2",
    ]);
    expect(data.edges).toHaveLength(5);
    const style = (
      latestGraph().options.node as {
        style: (datum: unknown) => Record<string, unknown>;
      }
    ).style;
    expect(style(data.nodes[1])).toMatchObject({
      supplierName: "External Partners Ltd",
      contractor: true,
    });
    expect(style(data.nodes[2])).toMatchObject({
      supplierName: "",
      contractor: false,
    });
  });

  it("uses card-aware compact-box spacing and gives custom handlers sole ownership of selection", async () => {
    render(<OrgChartGraph onRenderError={vi.fn()} roots={roots} />);
    await waitFor(() => expect(g6.instances).toHaveLength(1));

    const graph = latestGraph();
    expect(graph.options.renderer).toBeUndefined();
    const layout = graph.options.layout as {
      type: string;
      direction: string;
      getWidth: (datum: { id: string }) => number;
      getHeight: (datum: { id: string }) => number;
      getHGap: (datum: { id: string }) => number;
      getVGap: (datum: { id: string }) => number;
    };
    expect(layout).toMatchObject({ type: "compact-box", direction: "TB" });
    expect(layout.getWidth({ id: "root-1" })).toBe(260);
    expect(layout.getHeight({ id: "root-1" })).toBe(ORG_CHART_NODE_HEIGHT);
    expect(layout.getHGap({ id: "root-1" })).toBe(50);
    expect(layout.getVGap({ id: "root-1" })).toBe(70);
    expect(layout.getWidth({ id: "__simple_org_chart_forest_root__" })).toBe(1);
    expect(layout.getHeight({ id: "__simple_org_chart_forest_root__" })).toBe(1);
    expect(graph.options.behaviors).toEqual([
      "drag-canvas",
      "zoom-canvas",
      "optimize-viewport-transform",
    ]);
    expect(graph.options.behaviors).not.toContain("drag-element");
    expect(graph.options.behaviors).not.toContain("collapse-expand");
  });

  it("registers the native employee node once across remounts", async () => {
    const first = render(<OrgChartGraph onRenderError={vi.fn()} roots={roots} />);
    await waitFor(() => expect(g6.instances).toHaveLength(1));
    first.unmount();
    render(<OrgChartGraph onRenderError={vi.fn()} roots={roots} />);
    await waitFor(() => expect(g6.instances).toHaveLength(2));

    expect(g6.registrationCalls).toHaveLength(1);
    expect(g6.registrationCalls[0]).toEqual([
      "node",
      "simple-org-chart-employee",
      expect.any(Function),
    ]);
  });

  it("fits only the first non-zero viewport and preserves navigation on later resize", async () => {
    render(<OrgChartGraph onRenderError={vi.fn()} roots={roots} />);
    const graph = latestGraph();
    await waitFor(() => expect(graph.render).toHaveBeenCalledTimes(1));

    act(() => ResizeObserverFake.instances[0]?.notify());
    await waitFor(() => {
      expect(graph.resize).toHaveBeenCalledWith(800, 520);
      expect(graph.fitView).toHaveBeenCalledTimes(1);
    });

    act(() => graph.emit("canvas:dragstart"));
    act(() => ResizeObserverFake.instances[0]?.notify());
    await waitFor(() => expect(graph.resize).toHaveBeenCalledTimes(2));
    expect(graph.fitView).toHaveBeenCalledTimes(1);
  });

  it("fits after render when the initial resize arrives while layout is pending", async () => {
    let resolveRender: (() => void) | undefined;
    g6.setNextRender(
      new Promise((resolve) => {
        resolveRender = resolve;
      }),
    );
    render(<OrgChartGraph onRenderError={vi.fn()} roots={roots} />);
    const graph = latestGraph();

    act(() => ResizeObserverFake.instances[0]?.notify());
    await waitFor(() => expect(graph.resize).toHaveBeenCalledWith(800, 520));
    expect(graph.fitView).not.toHaveBeenCalled();

    await act(async () => resolveRender?.());

    await waitFor(() => expect(graph.fitView).toHaveBeenCalledTimes(1));
  });

  it("brings a deep focus fully into a short viewport when fitting reaches the minimum zoom", async () => {
    vi.spyOn(HTMLElement.prototype, "clientWidth", "get").mockReturnValue(360);
    vi.spyOn(HTMLElement.prototype, "clientHeight", "get").mockReturnValue(480);
    const onRenderError = vi.fn();
    render(
      <OrgChartGraph
        focusedUserId="employee-19"
        onRenderError={onRenderError}
        roots={deepChain(19)}
      />,
    );
    const graph = latestGraph();
    const viewport = simulateViewportGeometry(graph);

    await waitFor(() => expect(graph.fitView).toHaveBeenCalledTimes(1));

    expect(graph.getZoom()).toBe(0.25);
    const { min, max } = viewport.boundsInViewport("employee-19");
    expect(min[0]).toBeGreaterThanOrEqual(0);
    expect(min[1]).toBeGreaterThanOrEqual(0);
    expect(max[0]).toBeLessThanOrEqual(360);
    expect(max[1]).toBeLessThanOrEqual(480);
    expect(onRenderError).not.toHaveBeenCalled();

    act(() => {
      graph.emit("canvas:dragstart");
      viewport.panBy(30, -40);
      ResizeObserverFake.instances[0]?.notify();
    });
    await waitFor(() => expect(graph.resize).toHaveBeenCalledTimes(2));
    expect(viewport.boundsInViewport("employee-19")).toEqual({
      min: [min[0] + 30, min[1] - 40],
      max: [max[0] + 30, max[1] - 40],
    });
    expect(graph.fitView).toHaveBeenCalledTimes(1);
  });

  it("retains the fitted composition when the focused card is already fully visible", async () => {
    render(<OrgChartGraph focusedUserId="depth-1" onRenderError={vi.fn()} roots={roots} />);
    const graph = latestGraph();
    await waitFor(() => expect(graph.fitView).toHaveBeenCalledTimes(1));

    expect(graph.focusElement).not.toHaveBeenCalled();
  });

  it.each(["unmount", "supersede", "navigate"])(
    "does not reposition after %s during the initial fit",
    async (action) => {
      let resolveFit!: () => void;
      const pendingFit = new Promise<void>((resolve) => {
        resolveFit = resolve;
      });
      const onRenderError = vi.fn();
      const view = render(
        <OrgChartGraph focusedUserId="depth-1" onRenderError={onRenderError} roots={roots} />,
      );
      const graph = latestGraph();
      graph.fitView.mockReturnValueOnce(pendingFit);
      graph.getElementRenderBounds.mockReturnValue({ min: [0, 1000, 0], max: [260, 1124, 0] });
      await waitFor(() => expect(graph.fitView).toHaveBeenCalledTimes(1));

      if (action === "unmount") view.unmount();
      else if (action === "supersede")
        view.rerender(
          <OrgChartGraph focusedUserId="depth-2" onRenderError={onRenderError} roots={roots} />,
        );
      else act(() => graph.emit("canvas:wheel"));
      await act(async () => resolveFit());

      expect(graph.getElementRenderBounds).not.toHaveBeenCalled();
      expect(graph.focusElement).not.toHaveBeenCalled();
      expect(onRenderError).not.toHaveBeenCalled();
    },
  );

  it.each(["unmount", "supersede", "navigate"])(
    "does not reposition after %s while the initial zoom cap is pending",
    async (action) => {
      let resolveZoom!: () => void;
      const pendingZoom = new Promise<void>((resolve) => {
        resolveZoom = resolve;
      });
      const onRenderError = vi.fn();
      const view = render(
        <OrgChartGraph focusedUserId="depth-1" onRenderError={onRenderError} roots={roots} />,
      );
      const graph = latestGraph();
      graph.zoom = 1.5;
      graph.zoomTo.mockReturnValueOnce(pendingZoom);
      graph.getElementRenderBounds.mockReturnValue({ min: [0, 1000, 0], max: [260, 1124, 0] });
      await waitFor(() => expect(graph.zoomTo).toHaveBeenCalledTimes(1));

      if (action === "unmount") view.unmount();
      else if (action === "supersede")
        view.rerender(
          <OrgChartGraph focusedUserId="depth-2" onRenderError={onRenderError} roots={roots} />,
        );
      else act(() => graph.emit("canvas:dragstart"));
      await act(async () => resolveZoom());

      expect(graph.getElementRenderBounds).not.toHaveBeenCalled();
      expect(graph.focusElement).not.toHaveBeenCalled();
      expect(onRenderError).not.toHaveBeenCalled();
    },
  );

  it("keeps the viewport hidden until initial collapse visibility is synchronized", async () => {
    let resolveRender: (() => void) | undefined;
    g6.setNextRender(
      new Promise((resolve) => {
        resolveRender = resolve;
      }),
    );
    const view = render(<OrgChartGraph onRenderError={vi.fn()} roots={roots} />);
    const viewport = view.getByRole("region").querySelector<HTMLElement>("div");

    expect(viewport).toHaveStyle({ visibility: "hidden" });

    await act(async () => resolveRender?.());

    await waitFor(() => expect(viewport).toHaveStyle({ visibility: "visible" }));
  });

  it("ignores transform events emitted before the initial render completes", async () => {
    g6.setEmitTransformDuringRender(true);
    const onRenderError = vi.fn();

    render(<OrgChartGraph onRenderError={onRenderError} roots={roots} />);

    await waitFor(() => expect(latestGraph().render).toHaveBeenCalledTimes(1));
    expect(onRenderError).not.toHaveBeenCalled();
  });

  it("does not apply state to collapsed descendants that G6 has removed", async () => {
    render(<OrgChartGraph onRenderError={vi.fn()} roots={roots} />);
    const graph = latestGraph();

    await waitFor(() => expect(graph.setElementState).toHaveBeenCalled());

    const [states] = graph.setElementState.mock.calls.at(-1) ?? [];
    expect(Object.keys(states ?? {})).toEqual(["root-1", "depth-1", "root-2"]);
  });

  it("shows detail at the zoom threshold and for a selected node below it", async () => {
    render(<OrgChartGraph onRenderError={vi.fn()} roots={roots} />);
    const graph = latestGraph();
    await waitFor(() => expect(graph.render).toHaveBeenCalledTimes(1));

    graph.zoom = ORG_CHART_DETAIL_ZOOM;
    act(() => graph.emit("aftertransform", { data: { scale: ORG_CHART_DETAIL_ZOOM } }));
    await waitFor(() =>
      expect(graph.setElementState).toHaveBeenCalledWith(
        expect.objectContaining({ "root-1": ["detailed"] }),
        false,
      ),
    );

    graph.zoom = ORG_CHART_DETAIL_ZOOM - 0.01;
    act(() => graph.emit("node:click", { target: { id: "depth-1" } }));
    await waitFor(() =>
      expect(graph.setElementState).toHaveBeenCalledWith(
        expect.objectContaining({
          "root-1": [],
          "depth-1": ["selected", "detailed"],
        }),
        false,
      ),
    );
  });

  it.each([
    ["Enter", "{Enter}"],
    ["Space", " "],
  ])("tabs to the visible selected-person action and activates it with %s", async (_label, key) => {
    const onViewProfile = vi.fn();
    const occupiedRoots: PositionTreeNode[] = [
      {
        ...roots[0]!,
        occupancy: "OCCUPIED",
        occupant: { ...roots[0]!.occupant!, id: "person-root-1" },
        reports: [],
        reportCount: 0,
      },
    ];
    const user = userEvent.setup();
    render(
      <OrgChartGraph onRenderError={vi.fn()} onViewProfile={onViewProfile} roots={occupiedRoots} />,
    );
    const graph = latestGraph();
    await waitFor(() => expect(graph.render).toHaveBeenCalledTimes(1));
    expect(screen.queryByRole("button", { name: "View profile for Grace Hopper" })).toBeNull();

    act(() => graph.emit("node:click", { target: { id: "root-1" } }));
    const action = await screen.findByRole("button", { name: "View profile for Grace Hopper" });
    expect(action).toBeVisible();

    await user.tab();
    expect(action).toHaveFocus();
    await user.keyboard(key);

    expect(onViewProfile).toHaveBeenCalledExactlyOnceWith("person-root-1");
    expect(graph.setElementState.mock.calls.at(-1)?.[0]).toMatchObject({
      "root-1": ["selected", "detailed"],
    });
  });

  it("forwards edit requests for the current position only when editing is enabled", async () => {
    const onEditPosition = vi.fn();
    render(<OrgChartGraph onEditPosition={onEditPosition} onRenderError={vi.fn()} roots={roots} />);
    const graph = latestGraph();
    await waitFor(() => expect(graph.render).toHaveBeenCalledTimes(1));
    act(() => graph.emit("node:click", { target: { id: "depth-1" } }));
    const nodeOptions = graph.options.node as {
      style: (datum: Record<string, unknown>) => {
        onEditPosition?: (id: string, event: { stopPropagation: () => void }) => void;
      };
    };
    const event = { stopPropagation: vi.fn() };

    nodeOptions.style(graphData(graph).nodes[2]!).onEditPosition?.("depth-1", event);

    expect(onEditPosition).toHaveBeenCalledOnce();
    expect(onEditPosition).toHaveBeenCalledWith("depth-1");
    expect(event.stopPropagation).not.toHaveBeenCalled();

    const view = render(<OrgChartGraph onRenderError={vi.fn()} roots={roots} />);
    const graphWithoutEditing = latestGraph();
    await waitFor(() => expect(graphWithoutEditing.render).toHaveBeenCalledTimes(1));
    const optionsWithoutEditing = graphWithoutEditing.options.node as {
      style: (datum: Record<string, unknown>) => { onEditPosition?: unknown };
    };
    expect(
      optionsWithoutEditing.style(graphData(graphWithoutEditing).nodes[1]!).onEditPosition,
    ).toBeUndefined();
    view.unmount();
  });

  it("clears selection when blank canvas is clicked", async () => {
    render(<OrgChartGraph onRenderError={vi.fn()} roots={roots} />);
    const graph = latestGraph();
    await waitFor(() => expect(graph.render).toHaveBeenCalledTimes(1));
    act(() => graph.emit("node:click", { target: { id: "root-1" } }));
    graph.setElementState.mockClear();

    act(() => graph.emit("canvas:click"));

    await waitFor(() =>
      expect(graph.setElementState).toHaveBeenCalledWith(
        expect.objectContaining({ "root-1": [], "depth-1": [] }),
        false,
      ),
    );
  });

  it("initially selects and details the focus below the zoom threshold and collapses only below it", async () => {
    render(<OrgChartGraph focusedUserId="depth-1" onRenderError={vi.fn()} roots={roots} />);
    const graph = latestGraph();
    await waitFor(() => expect(graph.setElementState).toHaveBeenCalled());

    expect(graph.zoom).toBeLessThan(ORG_CHART_DETAIL_ZOOM);
    expect(graph.setElementState.mock.calls[0]?.[0]).toEqual({
      "root-1": [],
      "depth-1": ["selected", "detailed"],
      "depth-2": [],
      "root-2": [],
    });
    expect(graph.collapseElement.mock.calls.map(([id]) => id)).toEqual(["depth-2"]);
    expect(graph.hideElement).toHaveBeenCalledWith(
      ["depth-3", "org-chart-edge:depth-2:depth-3"],
      false,
    );

    act(() => graph.emit("node:click", { target: { id: "depth-2" } }));
    expect(graph.setElementState.mock.calls.at(-1)?.[0]).toMatchObject({
      "depth-1": [],
      "depth-2": ["selected", "detailed"],
    });

    const nodeOptions = graph.options.node as {
      style: (datum: Record<string, unknown>) => {
        onToggleReports: (id: string, event: { stopPropagation: () => void }) => void;
      };
    };
    const toggle = nodeOptions.style(graphData(graph).nodes[3]!).onToggleReports;
    const stopPropagation = vi.fn();
    toggle("depth-2", { stopPropagation });
    await waitFor(() =>
      expect(graph.setElementState.mock.calls.at(-1)?.[0]).toEqual({
        "root-1": [],
        "depth-1": [],
        "depth-2": ["selected", "detailed"],
        "depth-3": [],
        "root-2": [],
      }),
    );
    expect(graph.expandElement).toHaveBeenCalledWith("depth-2", { animation: false });
    toggle("depth-2", { stopPropagation });
    await waitFor(() =>
      expect(graph.setElementState.mock.calls.at(-1)?.[0]).not.toHaveProperty("depth-3"),
    );
    expect(graph.collapseElement).toHaveBeenLastCalledWith("depth-2", { animation: false });
    expect(stopPropagation).toHaveBeenCalledTimes(2);
  });

  it("reports an invalid focus before constructing the graph", () => {
    const onRenderError = vi.fn();
    render(<OrgChartGraph focusedUserId="missing" onRenderError={onRenderError} roots={roots} />);

    expect(onRenderError).toHaveBeenCalledTimes(1);
    expect(g6.instances).toHaveLength(0);
  });

  it("reinitializes for a changed focus and ignores the previous pending render", async () => {
    let resolveRender: (() => void) | undefined;
    g6.setNextRender(
      new Promise((resolve) => {
        resolveRender = resolve;
      }),
    );
    const onRenderError = vi.fn();
    const view = render(
      <OrgChartGraph focusedUserId="depth-1" onRenderError={onRenderError} roots={roots} />,
    );
    const previousGraph = latestGraph();
    g6.setNextRender(null);

    view.rerender(
      <OrgChartGraph focusedUserId="depth-2" onRenderError={onRenderError} roots={roots} />,
    );
    const graph = latestGraph();
    await waitFor(() =>
      expect(graph.setElementState).toHaveBeenCalledWith(
        expect.objectContaining({ "depth-2": ["selected", "detailed"], "depth-3": [] }),
        false,
      ),
    );
    expect(previousGraph.destroy).toHaveBeenCalledTimes(1);
    expect(ResizeObserverFake.instances[0]?.disconnect).toHaveBeenCalledTimes(1);
    await act(async () => resolveRender?.());
    expect(previousGraph.collapseElement).not.toHaveBeenCalled();
    expect(previousGraph.setElementState).not.toHaveBeenCalled();
    expect(onRenderError).not.toHaveBeenCalled();
  });

  it("uses current graph state to reveal and then hide reports from the same affordance", async () => {
    render(<OrgChartGraph onRenderError={vi.fn()} roots={roots} />);
    const graph = latestGraph();
    await waitFor(() => expect(graph.hideElement).toHaveBeenCalledTimes(1));
    graph.hideElement.mockClear();
    const nodeOptions = graph.options.node as {
      style: (datum: Record<string, unknown>) => {
        onToggleReports?: (id: string, event: { stopPropagation: () => void }) => void;
      };
    };
    const stopPropagation = vi.fn();

    nodeOptions.style(graphData(graph).nodes[2]!).onToggleReports?.("depth-1", { stopPropagation });
    await waitFor(() =>
      expect(graph.expandElement).toHaveBeenCalledWith("depth-1", { animation: false }),
    );
    await waitFor(() =>
      expect(graph.hideElement).toHaveBeenLastCalledWith(
        ["depth-3", "org-chart-edge:depth-2:depth-3"],
        false,
      ),
    );
    nodeOptions.style(graphData(graph).nodes[2]!).onToggleReports?.("depth-1", { stopPropagation });
    await waitFor(() =>
      expect(graph.collapseElement).toHaveBeenCalledWith("depth-1", { animation: false }),
    );
    await waitFor(() =>
      expect(graph.hideElement).toHaveBeenLastCalledWith(
        ["depth-2", "depth-3", "org-chart-edge:depth-1:depth-2", "org-chart-edge:depth-2:depth-3"],
        false,
      ),
    );

    expect(stopPropagation).toHaveBeenCalledTimes(2);
    expect(graph.setElementState).not.toHaveBeenCalledWith(
      expect.objectContaining({ "depth-1": ["selected", "detailed"] }),
      false,
    );
  });

  it("serializes rapid report operations across managers", async () => {
    render(<OrgChartGraph onRenderError={vi.fn()} roots={roots} />);
    const graph = latestGraph();
    await waitFor(() => expect(graph.hideElement).toHaveBeenCalledTimes(1));
    const nodeOptions = graph.options.node as {
      style: (datum: Record<string, unknown>) => {
        onToggleReports?: (id: string, event: { stopPropagation: () => void }) => void;
      };
    };
    let resolveExpand: (() => void) | undefined;
    g6.setNextExpand(
      new Promise((resolve) => {
        resolveExpand = resolve;
      }),
    );
    graph.collapseElement.mockClear();
    graph.expandElement.mockClear();

    nodeOptions
      .style(graphData(graph).nodes[2]!)
      .onToggleReports?.("depth-1", { stopPropagation: vi.fn() });
    nodeOptions
      .style(graphData(graph).nodes[1]!)
      .onToggleReports?.("root-1", { stopPropagation: vi.fn() });

    await waitFor(() =>
      expect(graph.expandElement).toHaveBeenCalledWith("depth-1", { animation: false }),
    );
    expect(graph.collapseElement).not.toHaveBeenCalledWith("root-1", { animation: false });

    await act(async () => resolveExpand?.());

    await waitFor(() =>
      expect(graph.collapseElement).toHaveBeenCalledWith("root-1", { animation: false }),
    );
  });

  it("loads and merges missing direct reports before revealing them, then caches the result", async () => {
    const loadedReport: PositionTreeNode = {
      ...roots[0]!.reports[0]!.reports[0]!,
      managerPositionId: "depth-1",
      reportCount: 0,
      reports: [],
    };
    const loadReports = vi.fn().mockResolvedValue({ status: "success", roots: [loadedReport] });
    render(
      <OrgChartGraph loadReports={loadReports} onRenderError={vi.fn()} roots={shallowRoots} />,
    );
    const graph = latestGraph();
    await waitFor(() => expect(graph.render).toHaveBeenCalledTimes(1));

    toggleReports(graph, "depth-1");

    await waitFor(() =>
      expect(loadReports).toHaveBeenCalledWith("depth-1", expect.any(AbortSignal)),
    );
    await waitFor(() => expect(graph.setData).toHaveBeenCalledTimes(1));
    expect(graphData(graph).nodes.map((node) => node.id)).toContain("depth-2");
    expect(graphData(graph).nodes.find((node) => node.id === "depth-2")?.style).toMatchObject({
      collapsed: false,
    });
    expect(graph.draw.mock.invocationCallOrder[0]).toBeLessThan(
      graph.expandElement.mock.invocationCallOrder.at(-1)!,
    );

    toggleReports(graph, "depth-1");
    await waitFor(() =>
      expect(graph.collapseElement).toHaveBeenCalledWith("depth-1", { animation: false }),
    );
    toggleReports(graph, "depth-1");
    await waitFor(() => expect(graph.expandElement).toHaveBeenCalledTimes(2));
    expect(loadReports).toHaveBeenCalledTimes(1);
  });

  it("reports newly merged direct reports to consumers", async () => {
    const loadedReport: PositionTreeNode = {
      ...roots[0]!.reports[0]!.reports[0]!,
      managerPositionId: "depth-1",
      team: { id: "team-2", name: "Analytics", colour: "#abcdef" },
      reportCount: 0,
      reports: [],
    };
    const loadReports = vi.fn().mockResolvedValue({ status: "success", roots: [loadedReport] });
    const onReportsLoaded = vi.fn();
    render(
      <OrgChartGraph
        loadReports={loadReports}
        onRenderError={vi.fn()}
        onReportsLoaded={onReportsLoaded}
        roots={shallowRoots}
      />,
    );
    const graph = latestGraph();
    await waitFor(() => expect(graph.render).toHaveBeenCalledTimes(1));

    toggleReports(graph, "depth-1");

    await waitFor(() => expect(graph.setData).toHaveBeenCalledTimes(1));
    expect(onReportsLoaded).toHaveBeenCalledWith([loadedReport], "depth-1");
  });

  it("renders a newly loaded manager as collapsed until its own reports are fetched", async () => {
    const loadedManager: PositionTreeNode = {
      ...roots[0]!.reports[0]!.reports[0]!,
      managerPositionId: "depth-1",
      reportCount: 2,
      reports: [],
    };
    const loadReports = vi.fn().mockResolvedValue({ status: "success", roots: [loadedManager] });
    render(
      <OrgChartGraph loadReports={loadReports} onRenderError={vi.fn()} roots={shallowRoots} />,
    );
    const graph = latestGraph();
    await waitFor(() => expect(graph.render).toHaveBeenCalledTimes(1));

    toggleReports(graph, "depth-1");

    await waitFor(() => expect(graph.setData).toHaveBeenCalledTimes(1));
    expect(graphData(graph).nodes.find((node) => node.id === "depth-2")?.style).toMatchObject({
      collapsed: true,
    });
  });

  it("removes a stale report affordance after a successful empty response", async () => {
    const loadReports = vi.fn().mockResolvedValue({ status: "success", roots: [] });
    render(
      <OrgChartGraph loadReports={loadReports} onRenderError={vi.fn()} roots={shallowRoots} />,
    );
    const graph = latestGraph();
    await waitFor(() => expect(graph.render).toHaveBeenCalledTimes(1));

    toggleReports(graph, "depth-1");

    await waitFor(() => expect(graph.setData).toHaveBeenCalledTimes(1));
    expect(graphData(graph).nodes.find((node) => node.id === "depth-1")?.data).toMatchObject({
      reportCount: 0,
    });
    expect(graph.expandElement).not.toHaveBeenCalledWith("depth-1", expect.anything());
  });

  it("reports a dynamic load failure without expanding the manager", async () => {
    const onRenderError = vi.fn();
    const loadReports = vi.fn().mockResolvedValue({ status: "failure" });
    render(
      <OrgChartGraph
        loadReports={loadReports}
        onRenderError={onRenderError}
        roots={shallowRoots}
      />,
    );
    const graph = latestGraph();
    await waitFor(() => expect(graph.render).toHaveBeenCalledTimes(1));

    toggleReports(graph, "depth-1");

    await waitFor(() => expect(onRenderError).toHaveBeenCalledTimes(1));
    expect(graph.expandElement).not.toHaveBeenCalledWith("depth-1", expect.anything());
  });

  it("serializes dynamic loads for different managers", async () => {
    let resolveFirst!: (value: { status: "success"; roots: PositionTreeNode[] }) => void;
    const first = new Promise<{ status: "success"; roots: PositionTreeNode[] }>((resolve) => {
      resolveFirst = resolve;
    });
    const twoManagers: PositionTreeNode[] = [
      {
        ...roots[0]!,
        reportCount: 2,
        reports: [
          {
            ...roots[0]!.reports[0]!,
            id: "manager-1",
            managerPositionId: "root-1",
            reports: [],
            reportCount: 1,
          },
          {
            ...roots[0]!.reports[0]!,
            id: "manager-2",
            managerPositionId: "root-1",
            reports: [],
            reportCount: 1,
          },
        ],
      },
    ];
    const loadReports = vi
      .fn()
      .mockReturnValueOnce(first)
      .mockResolvedValueOnce({ status: "success", roots: [] });
    render(<OrgChartGraph loadReports={loadReports} onRenderError={vi.fn()} roots={twoManagers} />);
    const graph = latestGraph();
    await waitFor(() => expect(graph.render).toHaveBeenCalledTimes(1));

    toggleReports(graph, "manager-1");
    toggleReports(graph, "manager-2");
    await waitFor(() => expect(loadReports).toHaveBeenCalledTimes(1));

    await act(async () => resolveFirst({ status: "success", roots: [] }));
    await waitFor(() => expect(loadReports).toHaveBeenCalledTimes(2));
    expect(loadReports.mock.calls.map(([id]) => id)).toEqual(["manager-1", "manager-2"]);
  });

  it("aborts and ignores an in-flight dynamic load after unmount", async () => {
    let resolveLoad!: (value: { status: "success"; roots: PositionTreeNode[] }) => void;
    const pending = new Promise<{ status: "success"; roots: PositionTreeNode[] }>((resolve) => {
      resolveLoad = resolve;
    });
    const loadReports = vi.fn().mockReturnValue(pending);
    const onRenderError = vi.fn();
    const view = render(
      <OrgChartGraph
        loadReports={loadReports}
        onRenderError={onRenderError}
        roots={shallowRoots}
      />,
    );
    const graph = latestGraph();
    await waitFor(() => expect(graph.render).toHaveBeenCalledTimes(1));
    toggleReports(graph, "depth-1");
    await waitFor(() => expect(loadReports).toHaveBeenCalledTimes(1));
    const signal = loadReports.mock.calls[0]?.[1] as AbortSignal;

    view.unmount();
    expect(signal.aborted).toBe(true);
    await act(async () => resolveLoad({ status: "success", roots: [] }));

    expect(graph.setData).not.toHaveBeenCalled();
    expect(onRenderError).not.toHaveBeenCalled();
  });

  it("keeps the viewport hidden while report visibility is synchronized", async () => {
    const view = render(<OrgChartGraph onRenderError={vi.fn()} roots={roots} />);
    const graph = latestGraph();
    await waitFor(() => expect(graph.hideElement).toHaveBeenCalledTimes(1));
    const viewport = view.getByRole("region").querySelector<HTMLElement>("div");
    const nodeOptions = graph.options.node as {
      style: (datum: Record<string, unknown>) => {
        onToggleReports?: (id: string, event: { stopPropagation: () => void }) => void;
      };
    };
    let resolveExpand: (() => void) | undefined;
    g6.setNextExpand(
      new Promise((resolve) => {
        resolveExpand = resolve;
      }),
    );

    nodeOptions
      .style(graphData(graph).nodes[2]!)
      .onToggleReports?.("depth-1", { stopPropagation: vi.fn() });

    await waitFor(() =>
      expect(graph.expandElement).toHaveBeenCalledWith("depth-1", { animation: false }),
    );
    expect(viewport).toHaveStyle({ visibility: "hidden" });

    await act(async () => resolveExpand?.());

    await waitFor(() => expect(viewport).toHaveStyle({ visibility: "visible" }));
  });

  it("renders expanded data before collapsing deeper managers first", async () => {
    render(<OrgChartGraph onRenderError={vi.fn()} roots={roots} />);
    const graph = latestGraph();
    await waitFor(() => expect(graph.collapseElement).toHaveBeenCalledTimes(2));
    const nodes = graphData(graph).nodes;

    expect(graph.render.mock.invocationCallOrder[0]).toBeLessThan(
      graph.collapseElement.mock.invocationCallOrder[0]!,
    );
    expect(graph.collapseElement.mock.calls.map(([id]) => id)).toEqual(["depth-2", "depth-1"]);
    expect(graph.hideElement).toHaveBeenCalledWith(
      ["depth-2", "depth-3", "org-chart-edge:depth-1:depth-2", "org-chart-edge:depth-2:depth-3"],
      false,
    );
    expect(graph.layout).toHaveBeenCalledTimes(1);
    expect(nodes.find((node) => node.id === "depth-1")?.style).toMatchObject({ collapsed: true });
    expect(nodes.find((node) => node.id === "depth-2")?.style).toMatchObject({ collapsed: true });
  });

  it("reports constructor and asynchronous render failures", async () => {
    const constructorError = vi.fn();
    g6.setConstructorError(new Error("constructor failed"));
    const first = render(<OrgChartGraph onRenderError={constructorError} roots={roots} />);
    await waitFor(() => expect(constructorError).toHaveBeenCalledTimes(1));
    first.unmount();

    g6.setConstructorError(null);
    g6.setNextRender(Promise.reject(new Error("render failed")));
    const renderError = vi.fn();
    render(<OrgChartGraph onRenderError={renderError} roots={roots} />);
    await waitFor(() => expect(renderError).toHaveBeenCalledTimes(1));
  });

  it("ignores render completion or rejection after unmount", async () => {
    let rejectRender: ((error: Error) => void) | undefined;
    g6.setNextRender(
      new Promise((_resolve, reject) => {
        rejectRender = reject;
      }),
    );
    const onRenderError = vi.fn();
    const view = render(<OrgChartGraph onRenderError={onRenderError} roots={roots} />);
    const graph = latestGraph();
    view.unmount();

    await act(async () => rejectRender?.(new Error("late failure")));

    expect(onRenderError).not.toHaveBeenCalled();
    expect(graph.fitView).not.toHaveBeenCalled();
  });

  it("stops visibility synchronization when unmounted during a graph update", async () => {
    let resolveHide: (() => void) | undefined;
    g6.setNextHide(
      new Promise((resolve) => {
        resolveHide = resolve;
      }),
    );
    const view = render(<OrgChartGraph onRenderError={vi.fn()} roots={roots} />);
    const graph = latestGraph();
    await waitFor(() => expect(graph.hideElement).toHaveBeenCalledTimes(1));

    view.unmount();
    await act(async () => resolveHide?.());

    expect(graph.showElement).not.toHaveBeenCalled();
    expect(graph.layout).not.toHaveBeenCalled();
  });

  it("disconnects observers and graph listeners before destroying the instance", async () => {
    const view = render(<OrgChartGraph onRenderError={vi.fn()} roots={roots} />);
    const graph = latestGraph();
    await waitFor(() => expect(graph.render).toHaveBeenCalledTimes(1));

    view.unmount();

    expect(ResizeObserverFake.instances[0]?.disconnect).toHaveBeenCalledTimes(1);
    expect(graph.off).toHaveBeenCalled();
    expect(graph.destroy).toHaveBeenCalledTimes(1);
    expect(g6.lifecycle.at(-1)).toBe("graph.destroy");
  });
});
