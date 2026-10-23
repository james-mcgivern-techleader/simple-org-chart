import { act, render, waitFor } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

import { ORG_CHART_DETAIL_ZOOM, type UserTreeNode } from "./org-chart-model";

type GraphHandler = (event: unknown) => void;

const g6 = vi.hoisted(() => {
  const instances: FakeGraph[] = [];
  const registrationCalls: unknown[][] = [];
  const register = (...args: unknown[]): void => {
    registrationCalls.push(args);
  };
  let constructorError: Error | null = null;
  let nextRender: Promise<void> | null = null;
  const lifecycle: string[] = [];

  class FakeGraph {
    readonly handlers = new Map<string, Set<GraphHandler>>();
    readonly options: Record<string, unknown>;
    zoom = 0.5;
    readonly render = vi.fn(() => nextRender ?? Promise.resolve());
    readonly resize = vi.fn();
    readonly fitView = vi.fn(() => Promise.resolve());
    readonly setElementState = vi.fn(() => Promise.resolve());
    readonly collapseElement = vi.fn(() => Promise.resolve());
    readonly expandElement = vi.fn(() => Promise.resolve());
    readonly destroy = vi.fn(() => lifecycle.push("graph.destroy"));
    readonly getZoom = vi.fn(() => this.zoom);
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

import { OrgChartGraph } from "./org-chart-graph";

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

const roots: UserTreeNode[] = [
  {
    id: "root-1",
    fullName: "Grace Hopper",
    email: "grace@example.com",
    managerId: null,
    team: { id: "team-1", name: "Platform", colour: "#123456" },
    jobRole: { id: "role-1", name: "Director" },
    roles: ["USER"],
    reports: [
      {
        id: "depth-1",
        fullName: "Margaret Hamilton",
        email: "margaret@example.com",
        managerId: "root-1",
        team: null,
        jobRole: { id: "role-2", name: "Lead" },
        roles: ["USER"],
        reports: [
          {
            id: "depth-2",
            fullName: "Katherine Johnson",
            email: "katherine@example.com",
            managerId: "depth-1",
            team: null,
            jobRole: null,
            roles: ["USER"],
            reports: [
              {
                id: "depth-3",
                fullName: "Mary Jackson",
                email: "mary@example.com",
                managerId: "depth-2",
                team: null,
                jobRole: null,
                roles: ["USER"],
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
    fullName: "Dorothy Vaughan",
    email: "dorothy@example.com",
    managerId: null,
    team: null,
    jobRole: null,
    roles: ["USER"],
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

describe("OrgChartGraph", () => {
  beforeEach(() => {
    g6.instances.length = 0;
    g6.lifecycle.length = 0;
    g6.setConstructorError(null);
    g6.setNextRender(null);
    ResizeObserverFake.instances.length = 0;
    vi.stubGlobal("ResizeObserver", ResizeObserverFake);
    vi.spyOn(HTMLElement.prototype, "clientWidth", "get").mockReturnValue(800);
    vi.spyOn(HTMLElement.prototype, "clientHeight", "get").mockReturnValue(520);
  });

  afterEach(() => {
    vi.restoreAllMocks();
    vi.unstubAllGlobals();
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
    expect(layout.getHeight({ id: "root-1" })).toBe(124);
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
    g6.setNextRender(new Promise((resolve) => {
      resolveRender = resolve;
    }));
    render(<OrgChartGraph onRenderError={vi.fn()} roots={roots} />);
    const graph = latestGraph();

    act(() => ResizeObserverFake.instances[0]?.notify());
    await waitFor(() => expect(graph.resize).toHaveBeenCalledWith(800, 520));
    expect(graph.fitView).not.toHaveBeenCalled();

    await act(async () => resolveRender?.());

    await waitFor(() => expect(graph.fitView).toHaveBeenCalledTimes(1));
  });

  it("shows detail at the zoom threshold and for a selected node below it", async () => {
    render(<OrgChartGraph onRenderError={vi.fn()} roots={roots} />);
    const graph = latestGraph();
    await waitFor(() => expect(graph.render).toHaveBeenCalledTimes(1));

    graph.zoom = ORG_CHART_DETAIL_ZOOM;
    act(() => graph.emit("aftertransform", { data: { scale: ORG_CHART_DETAIL_ZOOM } }));
    await waitFor(() => expect(graph.setElementState).toHaveBeenCalledWith(
      expect.objectContaining({ "root-1": ["detailed"] }),
      false,
    ));

    graph.zoom = ORG_CHART_DETAIL_ZOOM - 0.01;
    act(() => graph.emit("node:click", { target: { id: "depth-1" } }));
    await waitFor(() => expect(graph.setElementState).toHaveBeenCalledWith(
      expect.objectContaining({
        "root-1": [],
        "depth-1": ["selected", "detailed"],
      }),
      false,
    ));
  });

  it("clears selection when blank canvas is clicked", async () => {
    render(<OrgChartGraph onRenderError={vi.fn()} roots={roots} />);
    const graph = latestGraph();
    await waitFor(() => expect(graph.render).toHaveBeenCalledTimes(1));
    act(() => graph.emit("node:click", { target: { id: "root-1" } }));
    graph.setElementState.mockClear();

    act(() => graph.emit("canvas:click"));

    await waitFor(() => expect(graph.setElementState).toHaveBeenCalledWith(
      expect.objectContaining({ "root-1": [], "depth-1": [] }),
      false,
    ));
  });

  it("expands or collapses only from the report affordance without selecting the node", async () => {
    render(<OrgChartGraph onRenderError={vi.fn()} roots={roots} />);
    const graph = latestGraph();
    await waitFor(() => expect(graph.render).toHaveBeenCalledTimes(1));
    const nodeOptions = graph.options.node as {
      style: (datum: Record<string, unknown>) => {
        onToggleReports?: (id: string, collapsed: boolean, event: { stopPropagation: () => void }) => void;
      };
    };
    const stopPropagation = vi.fn();

    nodeOptions.style(graphData(graph).nodes[2]!).onToggleReports?.(
      "depth-1",
      true,
      { stopPropagation },
    );
    await waitFor(() => expect(graph.expandElement).toHaveBeenCalledWith("depth-1", { animation: false }));
    nodeOptions.style(graphData(graph).nodes[1]!).onToggleReports?.(
      "root-1",
      false,
      { stopPropagation },
    );
    await waitFor(() => expect(graph.collapseElement).toHaveBeenCalledWith("root-1", { animation: false }));

    expect(stopPropagation).toHaveBeenCalledTimes(2);
    expect(graph.setElementState).not.toHaveBeenCalledWith(
      expect.objectContaining({ "depth-1": ["selected", "detailed"] }),
      false,
    );
  });

  it("keeps deeper managers collapsed when their parent expands", async () => {
    render(<OrgChartGraph onRenderError={vi.fn()} roots={roots} />);
    await waitFor(() => expect(g6.instances).toHaveLength(1));
    const nodes = graphData(latestGraph()).nodes;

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
    g6.setNextRender(new Promise((_resolve, reject) => {
      rejectRender = reject;
    }));
    const onRenderError = vi.fn();
    const view = render(<OrgChartGraph onRenderError={onRenderError} roots={roots} />);
    const graph = latestGraph();
    view.unmount();

    await act(async () => rejectRender?.(new Error("late failure")));

    expect(onRenderError).not.toHaveBeenCalled();
    expect(graph.fitView).not.toHaveBeenCalled();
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
