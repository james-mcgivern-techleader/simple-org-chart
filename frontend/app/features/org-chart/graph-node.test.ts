import { beforeEach, describe, expect, it, vi } from "vitest";

const g6 = vi.hoisted(() => {
  let clickListener: ((event: { stopPropagation: () => void }) => void) | undefined;
  let clickTarget: object | undefined;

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
      if (key !== "report-affordance" || attributes === false) {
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
    reset: () => {
      clickListener = undefined;
      clickTarget = undefined;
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
});
