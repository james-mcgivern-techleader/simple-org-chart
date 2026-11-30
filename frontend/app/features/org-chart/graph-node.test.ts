import { beforeEach, describe, expect, it, vi } from "vitest";

const g6 = vi.hoisted(() => {
  type FakeShape = {
    addEventListener: (type: string, listener: unknown) => void;
    removeEventListener: (type: string, listener: unknown) => void;
  };
  const shapes: Record<string, Record<string, unknown>> = {};
  const listeners = new Map<string, (event: { stopPropagation: () => void }) => void>();
  const destroyHooks = new Map<string, (shape: FakeShape) => void>();
  const shapeObjects = new Map<string, FakeShape>();

  class FakeRect {
    parsedAttributes: unknown;

    constructor(attributes: Record<string, unknown>) {
      this.parsedAttributes = attributes;
      (
        this as unknown as { render: (attrs: Record<string, unknown>, container: object) => void }
      ).render(attributes, {});
    }

    render(): void {}

    upsert(
      key: string,
      _shape: unknown,
      attributes: Record<string, unknown> | false,
      _container: unknown,
      hooks?: {
        afterCreate?: (shape: FakeShape) => void;
        beforeDestroy?: (shape: FakeShape) => void;
      },
    ): void {
      if (attributes === false) {
        delete shapes[key];
        return;
      }
      shapes[key] = attributes;
      const shape = {
        addEventListener(_type: string, listener: unknown) {
          if (typeof listener === "function") {
            listeners.set(key, listener as (event: { stopPropagation: () => void }) => void);
          } else if (
            typeof listener === "object" &&
            listener !== null &&
            "handleEvent" in listener
          ) {
            listeners.set(
              key,
              (
                listener as {
                  handleEvent: (event: { stopPropagation: () => void }) => void;
                }
              ).handleEvent,
            );
          } else {
            throw new TypeError("listener must be a function or event-listener object");
          }
        },
        removeEventListener(_type: string, listener: unknown) {
          if (listeners.get(key) === listener) listeners.delete(key);
        },
      };
      shapeObjects.set(key, shape);
      hooks?.afterCreate?.(shape);
      if (hooks?.beforeDestroy) destroyHooks.set(key, hooks.beforeDestroy);
    }
  }

  return {
    FakeRect,
    click: (key: string, event: { stopPropagation: () => void }) => {
      listeners.get(key)?.call(shapeObjects.get(key), event);
    },
    destroy: (key: string) => {
      const shape = shapeObjects.get(key);
      if (shape) destroyHooks.get(key)?.(shape);
    },
    hasListener: (key: string) => listeners.has(key),
    shapes,
    reset: () => {
      listeners.clear();
      destroyHooks.clear();
      shapeObjects.clear();
      Object.keys(shapes).forEach((key) => delete shapes[key]);
    },
  };
});

vi.mock("@antv/g", () => ({ Rect: class {}, Text: class {} }));
vi.mock("@antv/g6", () => ({
  ExtensionCategory: { NODE: "node" },
  Rect: g6.FakeRect,
  register: vi.fn(),
}));

import { OrgChartEmployeeNode } from "./graph-node";

describe("OrgChartEmployeeNode", () => {
  beforeEach(() => g6.reset());

  it("renders explicit vacancy and role in compact cards without personal details or person edit", () => {
    const attributes = {
      employeeId: "position",
      vacant: true,
      fullName: "Vacant",
      email: "",
      supplierName: "",
      contractor: false,
      jobRoleName: "Engineering Lead",
      textColour: "#ffffff",
      reportCount: 2,
      collapsed: true,
      detailed: false,
      selected: true,
      onToggleReports: vi.fn(),
    };
    new (OrgChartEmployeeNode as unknown as new (value: typeof attributes) => OrgChartEmployeeNode)(
      attributes,
    );
    expect(g6.shapes.name?.text).toBe("Vacant");
    expect(g6.shapes.role?.text).toBe("Engineering Lead");
    expect(g6.shapes.email).toBeUndefined();
    expect(g6.shapes.supplier).toBeUndefined();
    expect(g6.shapes["edit-hit-area"]).toBeUndefined();
    new (OrgChartEmployeeNode as unknown as new (value: typeof attributes) => OrgChartEmployeeNode)(
      { ...attributes, detailed: true },
    );
    expect(g6.shapes.email).toBeUndefined();
    expect(g6.shapes.supplier).toBeUndefined();
    expect(g6.shapes["edit-hit-area"]).toBeUndefined();
    g6.click("report-affordance", { stopPropagation: vi.fn() });
    expect(attributes.onToggleReports).toHaveBeenCalled();
  });

  it("keeps the report listener bound to the employee node when the Canvas event target invokes it", () => {
    const onToggleReports = vi.fn();
    const attributes = {
      employeeId: "manager",
      fullName: "Manager",
      email: "manager@example.com",
      supplierName: "",
      contractor: false,
      jobRoleName: "Director",
      textColour: "#000000",
      reportCount: 1,
      collapsed: false,
      detailed: true,
      selected: false,
      onToggleReports,
    };
    const createNode = (): unknown =>
      new (
        OrgChartEmployeeNode as unknown as new (value: typeof attributes) => OrgChartEmployeeNode
      )(attributes);

    expect(createNode).not.toThrow();
    const event = { stopPropagation: vi.fn() };
    g6.click("report-affordance", event);
    expect(onToggleReports).toHaveBeenCalledWith("manager", event);
  });

  it("renders the pencil only for a selected editable employee", () => {
    const attributes = {
      employeeId: "employee-1",
      fullName: "Ada Lovelace",
      email: "ada@example.com",
      supplierName: "",
      contractor: false,
      jobRoleName: "Engineer",
      textColour: "#000000",
      reportCount: 0,
      collapsed: false,
      detailed: true,
      selected: false,
      onEditPosition: vi.fn(),
    };
    const renderNode = (overrides: Partial<typeof attributes> = {}): void => {
      new (
        OrgChartEmployeeNode as unknown as new (value: typeof attributes) => OrgChartEmployeeNode
      )({
        ...attributes,
        ...overrides,
      });
    };

    renderNode();
    expect(g6.shapes["edit-hit-area"]).toBeUndefined();
    expect(g6.shapes["edit-icon"]).toBeUndefined();

    renderNode({ selected: true });
    expect(g6.shapes["edit-hit-area"]).toMatchObject({
      cursor: "pointer",
      height: 36,
      width: 36,
    });
    expect(g6.shapes["edit-hit-area"]?.x).toBeGreaterThan(0);
    expect(g6.shapes["edit-hit-area"]?.y).toBeLessThan(0);
    expect(g6.shapes["edit-icon"]).toMatchObject({ text: "✎", pointerEvents: "none" });

    renderNode({ onEditPosition: undefined, selected: true });
    expect(g6.shapes["edit-hit-area"]).toBeUndefined();
    expect(g6.shapes["edit-icon"]).toBeUndefined();
  });

  it("invokes edit once for the clicked employee and stops propagation", () => {
    const onEditPosition = vi.fn();
    const attributes = {
      employeeId: "employee-1",
      fullName: "Ada Lovelace",
      email: "ada@example.com",
      supplierName: "",
      contractor: false,
      jobRoleName: "Engineer",
      textColour: "#000000",
      reportCount: 0,
      collapsed: false,
      detailed: true,
      selected: true,
      onEditPosition,
    };
    const node = new (
      OrgChartEmployeeNode as unknown as new (value: typeof attributes) => OrgChartEmployeeNode
    )(attributes);
    const event = { stopPropagation: vi.fn() };

    g6.click("edit-hit-area", event);
    expect(event.stopPropagation).toHaveBeenCalledTimes(1);
    expect(onEditPosition).toHaveBeenCalledWith("employee-1", event);

    (node as unknown as { parsedAttributes: typeof attributes }).parsedAttributes = {
      ...attributes,
      employeeId: "employee-2",
    };
    g6.click("edit-hit-area", event);
    expect(onEditPosition).toHaveBeenLastCalledWith("employee-2", event);
    expect(onEditPosition).toHaveBeenCalledTimes(2);
  });

  it("shows View profile only for a selected occupied node and stops graph propagation", () => {
    const onViewProfile = vi.fn();
    const attributes = {
      employeeId: "position-1",
      personId: "person-1",
      vacant: false,
      fullName: "Ada Lovelace",
      email: "",
      supplierName: "",
      contractor: false,
      jobRoleName: "Engineer",
      textColour: "#000000",
      reportCount: 0,
      collapsed: false,
      detailed: true,
      selected: false,
      onViewProfile,
    };
    const renderNode = (overrides: Partial<typeof attributes> = {}): void => {
      new (
        OrgChartEmployeeNode as unknown as new (value: typeof attributes) => OrgChartEmployeeNode
      )({ ...attributes, ...overrides });
    };

    renderNode();
    expect(g6.shapes["profile-hit-area"]).toBeUndefined();
    expect(g6.shapes["profile-label"]).toBeUndefined();

    renderNode({ selected: true });
    expect(g6.shapes["profile-hit-area"]).toMatchObject({
      cursor: "pointer",
      pointerEvents: "all",
    });
    expect(g6.shapes["profile-label"]).toMatchObject({
      text: "View profile",
      pointerEvents: "none",
    });
    const event = { stopPropagation: vi.fn() };
    g6.click("profile-hit-area", event);
    expect(event.stopPropagation).toHaveBeenCalledOnce();
    expect(onViewProfile).toHaveBeenCalledExactlyOnceWith("person-1", event);

    renderNode({ selected: true, vacant: true });
    expect(g6.shapes["profile-hit-area"]).toBeUndefined();
    expect(g6.shapes["profile-label"]).toBeUndefined();
  });

  it("removes the profile listener when its selected-node hit area is destroyed", () => {
    const attributes = {
      employeeId: "position-1",
      personId: "person-1",
      fullName: "Ada Lovelace",
      email: "",
      supplierName: "",
      contractor: false,
      jobRoleName: "Engineer",
      textColour: "#000000",
      reportCount: 0,
      collapsed: false,
      detailed: true,
      selected: true,
      onViewProfile: vi.fn(),
    };
    new (OrgChartEmployeeNode as unknown as new (value: typeof attributes) => OrgChartEmployeeNode)(
      attributes,
    );

    expect(g6.hasListener("profile-hit-area")).toBe(true);
    g6.destroy("profile-hit-area");
    expect(g6.hasListener("profile-hit-area")).toBe(false);
  });

  it("reserves name space for the selected edit control", () => {
    const attributes = {
      employeeId: "employee-1",
      fullName: "Christopher Montgomery Jr",
      email: "christopher@example.com",
      supplierName: "",
      contractor: false,
      jobRoleName: "Engineer",
      textColour: "#000000",
      reportCount: 0,
      collapsed: false,
      detailed: true,
      selected: true,
      onEditPosition: vi.fn(),
    };

    new (OrgChartEmployeeNode as unknown as new (value: typeof attributes) => OrgChartEmployeeNode)(
      attributes,
    );
    expect(g6.shapes.name).toMatchObject({
      text: "Christopher Montgomery Jr",
      wordWrap: true,
      wordWrapWidth: 188,
      maxLines: 1,
      textOverflow: "ellipsis",
    });

    new (OrgChartEmployeeNode as unknown as new (value: typeof attributes) => OrgChartEmployeeNode)(
      {
        ...attributes,
        contractor: true,
      },
    );
    expect(g6.shapes.name).toMatchObject({
      text: "◆ Christopher Montgomery Jr ◆",
      wordWrapWidth: 188,
    });
  });

  it("removes the pencil listener when its hit area is destroyed", () => {
    const attributes = {
      employeeId: "employee-1",
      fullName: "Ada Lovelace",
      email: "ada@example.com",
      supplierName: "",
      contractor: false,
      jobRoleName: "Engineer",
      textColour: "#000000",
      reportCount: 0,
      collapsed: false,
      detailed: true,
      selected: true,
      onEditPosition: vi.fn(),
    };
    new (OrgChartEmployeeNode as unknown as new (value: typeof attributes) => OrgChartEmployeeNode)(
      attributes,
    );

    expect(g6.hasListener("edit-hit-area")).toBe(true);
    g6.destroy("edit-hit-area");
    expect(g6.hasListener("edit-hit-area")).toBe(false);
  });

  it("renders decorated contractor names in compact and detailed cards while reserving supplier and report lines", () => {
    const attributes = {
      employeeId: "manager",
      fullName: "External Contractor",
      email: "external@example.com",
      supplierName: "External Partners Ltd",
      contractor: true,
      jobRoleName: "Director",
      textColour: "#000000",
      reportCount: 2,
      collapsed: false,
      detailed: false,
      selected: false,
    };
    new (OrgChartEmployeeNode as unknown as new (value: typeof attributes) => OrgChartEmployeeNode)(
      attributes,
    );
    expect(g6.shapes.name?.text).toBe("◆ External Contractor ◆");
    expect(g6.shapes.supplier).toBeUndefined();

    new (OrgChartEmployeeNode as unknown as new (value: typeof attributes) => OrgChartEmployeeNode)(
      {
        ...attributes,
        detailed: true,
      },
    );
    expect(g6.shapes.name?.text).toBe("◆ External Contractor ◆");
    expect(g6.shapes.supplier).toMatchObject({ text: "External Partners Ltd", textAlign: "right" });
    expect(g6.shapes.supplier?.y).not.toBe(g6.shapes["report-affordance"]?.y);
  });

  it("truncates only a contractor's inner name and leaves employees undecorated", () => {
    const attributes = {
      employeeId: "long-name",
      fullName: "An exceptionally long external contractor name that cannot fit on a narrow card",
      email: "long@example.com",
      supplierName: "External Partners Ltd",
      contractor: true,
      jobRoleName: "",
      textColour: "#000000",
      reportCount: 0,
      collapsed: false,
      detailed: false,
      selected: false,
    };
    new (OrgChartEmployeeNode as unknown as new (value: typeof attributes) => OrgChartEmployeeNode)(
      attributes,
    );
    expect(g6.shapes.name?.text).toMatch(/^◆ .+… ◆$/);

    new (OrgChartEmployeeNode as unknown as new (value: typeof attributes) => OrgChartEmployeeNode)(
      {
        ...attributes,
        contractor: false,
        supplierName: "",
      },
    );
    expect(g6.shapes.name?.text).not.toContain("◆");
  });
});
