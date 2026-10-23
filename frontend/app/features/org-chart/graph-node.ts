import { Text, type FederatedPointerEvent, type Group } from "@antv/g";
import {
  ExtensionCategory,
  Rect,
  register,
  type RectStyleProps,
} from "@antv/g6";

import {
  ORG_CHART_NODE_HEIGHT,
  ORG_CHART_NODE_WIDTH,
  ORG_CHART_TEXT_MAX_LENGTH,
} from "./model";

export const ORG_CHART_EMPLOYEE_NODE_TYPE = "simple-org-chart-employee";

export type ReportAffordanceEvent = {
  stopPropagation: () => void;
};

export type ToggleReports = (
  id: string,
  event: ReportAffordanceEvent,
) => void;

type EmployeeNodeAttributes = Required<RectStyleProps> & {
  employeeId: string;
  fullName: string;
  email: string;
  jobRoleName: string;
  textColour: string;
  reportCount: number;
  collapsed: boolean;
  detailed?: boolean;
  selected?: boolean;
  onToggleReports?: ToggleReports;
};

function truncate(value: string): string {
  if (value.length <= ORG_CHART_TEXT_MAX_LENGTH) {
    return value;
  }
  return `${value.slice(0, ORG_CHART_TEXT_MAX_LENGTH - 1)}…`;
}

const reportClickListeners = new WeakMap<object, (event: FederatedPointerEvent) => void>();

export class OrgChartEmployeeNode extends Rect {
  private handleReportClick(event: FederatedPointerEvent): void {
    const attributes = this.parsedAttributes as EmployeeNodeAttributes;
    attributes.onToggleReports?.(
      attributes.employeeId,
      event,
    );
  }

  override render(attributes: Required<RectStyleProps>, container: Group): void {
    const employee = attributes as EmployeeNodeAttributes;
    super.render(attributes, container);

    this.upsert("name", Text, {
      x: -ORG_CHART_NODE_WIDTH / 2 + 16,
      y: employee.detailed ? -38 : 0,
      text: truncate(employee.fullName),
      fill: employee.textColour,
      fontFamily: "Inter, ui-sans-serif, system-ui, sans-serif",
      fontSize: 16,
      fontWeight: 700,
      textAlign: "left",
      textBaseline: "middle",
      pointerEvents: "none",
    }, container);

    this.upsert("role", Text, employee.detailed && employee.jobRoleName ? {
      x: -ORG_CHART_NODE_WIDTH / 2 + 16,
      y: -10,
      text: truncate(employee.jobRoleName),
      fill: employee.textColour,
      fontFamily: "Inter, ui-sans-serif, system-ui, sans-serif",
      fontSize: 13,
      fontWeight: 600,
      textAlign: "left",
      textBaseline: "middle",
      pointerEvents: "none",
    } : false, container);

    this.upsert("email", Text, employee.detailed ? {
      x: -ORG_CHART_NODE_WIDTH / 2 + 16,
      y: 16,
      text: truncate(employee.email),
      fill: employee.textColour,
      fontFamily: "Inter, ui-sans-serif, system-ui, sans-serif",
      fontSize: 12,
      textAlign: "left",
      textBaseline: "middle",
      pointerEvents: "none",
    } : false, container);

    this.upsert("report-affordance", Text, employee.detailed && employee.reportCount > 0 ? {
      x: -ORG_CHART_NODE_WIDTH / 2 + 16,
      y: 44,
      text: employee.collapsed ? `Show ${employee.reportCount} reports` : "Hide reports",
      fill: employee.textColour,
      fontFamily: "Inter, ui-sans-serif, system-ui, sans-serif",
      fontSize: 12,
      fontWeight: 700,
      cursor: "pointer",
      textAlign: "left",
      textBaseline: "middle",
    } : false, container, {
      afterCreate: (shape) => {
        const listener = (event: FederatedPointerEvent): void => this.handleReportClick(event);
        reportClickListeners.set(shape, listener);
        shape.addEventListener("click", listener);
      },
      beforeDestroy: (shape) => {
        const listener = reportClickListeners.get(shape);
        if (listener) {
          shape.removeEventListener("click", listener);
          reportClickListeners.delete(shape);
        }
      },
    });
  }
}

register(ExtensionCategory.NODE, ORG_CHART_EMPLOYEE_NODE_TYPE, OrgChartEmployeeNode);

export const ORG_CHART_EMPLOYEE_NODE_STYLE = {
  size: [ORG_CHART_NODE_WIDTH, ORG_CHART_NODE_HEIGHT] as [number, number],
  radius: 12,
  lineWidth: 1,
  shadowBlur: 18,
  shadowColor: "rgba(23, 33, 59, 0.14)",
  icon: false,
  label: false,
  port: false,
};
