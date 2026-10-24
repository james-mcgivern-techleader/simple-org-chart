import { beforeEach, describe, expect, it, vi } from "vitest";

const g6 = vi.hoisted(() => {
  let clickListener: ((event: { stopPropagation: () => void }) => void) | undefined;
  let clickTarget: object | undefined;
  const shapes: Record<string, Record<string, unknown>> = {};

  class FakeRect {
    parsedAttributes: unknown;

    constructor(attributes: Record<string, unknown>) {
      this.parsedAttributes = attributes;
      (this as unknown as { render: (attrs: Record<string, unknown>, container: object) => void })
        .render(attributes, {});
    }

    render(): void {}

    upsert(
      key: string,
      _shape: unknown,
      attributes: Record<string, unknown> | false,
      _container: unknown,
      hooks?: { afterCreate?: (shape: { addEventListener: (type: string, listener: unknown) => void }) => void },
    ): void {
      if (attributes === false) {
        delete shapes[key];
        return;
      }
      shapes[key] = attributes;
      if (key !== "report-affordance") {
        return;
      }
      hooks?.afterCreate?.({
        addEventListener(_type, listener) {
          if (typeof listener === "function") {
            clickListener = listener as (event: { stopPropagation: () => void }) => void;
          } else if (typeof listener === "object" && listener !== null && "handleEvent" in listener) {
            clickListener = (listener as {
              handleEvent: (event: { stopPropagation: () => void }) => void;
            }).handleEvent;
          } else {
            throw new TypeError("listener must be a function or event-listener object");
          }
          clickTarget = {};
        },
      });
    }
  }

  return {
    FakeRect,
    click: (event: { stopPropagation: () => void }) => {
      clickListener?.call(clickTarget, event);
    },
    shapes,
    reset: () => {
      clickListener = undefined;
      clickTarget = undefined;
      Object.keys(shapes).forEach((key) => delete shapes[key]);
    },
  };
});

vi.mock("@antv/g", () => ({ Text: class {} }));
vi.mock("@antv/g6", () => ({
  ExtensionCategory: { NODE: "node" },
  Rect: g6.FakeRect,
  register: vi.fn(),
}));

import { OrgChartEmployeeNode } from "./graph-node";

describe("OrgChartEmployeeNode", () => {
  beforeEach(() => g6.reset());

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
    const createNode = (): unknown => new (
      OrgChartEmployeeNode as unknown as new (value: typeof attributes) => OrgChartEmployeeNode
    )(attributes);

    expect(createNode).not.toThrow();
    const event = { stopPropagation: vi.fn() };
    g6.click(event);
    expect(onToggleReports).toHaveBeenCalledWith("manager", event);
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
    new (OrgChartEmployeeNode as unknown as new (value: typeof attributes) => OrgChartEmployeeNode)(attributes);
    expect(g6.shapes.name?.text).toBe("◆ External Contractor ◆");
    expect(g6.shapes.supplier).toBeUndefined();

    new (OrgChartEmployeeNode as unknown as new (value: typeof attributes) => OrgChartEmployeeNode)({
      ...attributes,
      detailed: true,
    });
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
    new (OrgChartEmployeeNode as unknown as new (value: typeof attributes) => OrgChartEmployeeNode)(attributes);
    expect(g6.shapes.name?.text).toMatch(/^◆ .+… ◆$/);

    new (OrgChartEmployeeNode as unknown as new (value: typeof attributes) => OrgChartEmployeeNode)({
      ...attributes,
      contractor: false,
      supplierName: "",
    });
    expect(g6.shapes.name?.text).not.toContain("◆");
  });
});
