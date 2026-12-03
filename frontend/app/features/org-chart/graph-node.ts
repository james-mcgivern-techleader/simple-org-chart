import { Rect as CanvasRect, Text, type FederatedPointerEvent, type Group } from "@antv/g";
import { ExtensionCategory, Rect, register, type RectStyleProps } from "@antv/g6";

import { ORG_CHART_NODE_HEIGHT, ORG_CHART_NODE_WIDTH, ORG_CHART_TEXT_MAX_LENGTH } from "./model";

export const ORG_CHART_EMPLOYEE_NODE_TYPE = "simple-org-chart-employee";
const EDITABLE_NAME_MAX_WIDTH = 188;

export type ReportAffordanceEvent = {
  stopPropagation: () => void;
};

export type ToggleReports = (id: string, event: ReportAffordanceEvent) => void;

export type EditPosition = (id: string, event: ReportAffordanceEvent) => void;
export type ViewProfile = (id: string, event: ReportAffordanceEvent) => void;

type EmployeeNodeAttributes = Required<RectStyleProps> & {
  historyAnnotation?: string;
  employeeId: string;
  personId?: string;
  vacant?: boolean;
  fullName: string;
  email: string;
  supplierName: string;
  contractor: boolean;
  jobRoleName: string;
  textColour: string;
  reportCount: number;
  collapsed: boolean;
  detailed?: boolean;
  selected?: boolean;
  onEditPosition?: EditPosition;
  onToggleReports?: ToggleReports;
  onViewProfile?: ViewProfile;
};

function truncate(value: string, maximumLength = ORG_CHART_TEXT_MAX_LENGTH): string {
  if (value.length <= maximumLength) {
    return value;
  }
  return `${value.slice(0, maximumLength - 1)}…`;
}

function displayName(employee: EmployeeNodeAttributes): string {
  if (!employee.contractor) {
    return truncate(employee.fullName);
  }
  const markerLength = "◆  ◆".length;
  return `◆ ${truncate(employee.fullName, ORG_CHART_TEXT_MAX_LENGTH - markerLength)} ◆`;
}

const reportClickListeners = new WeakMap<object, (event: FederatedPointerEvent) => void>();
const editClickListeners = new WeakMap<object, (event: FederatedPointerEvent) => void>();
const profileClickListeners = new WeakMap<object, (event: FederatedPointerEvent) => void>();

export class OrgChartEmployeeNode extends Rect {
  private handleEditClick(event: FederatedPointerEvent): void {
    event.stopPropagation();
    const attributes = this.parsedAttributes as EmployeeNodeAttributes;
    attributes.onEditPosition?.(attributes.employeeId, event);
  }

  private handleReportClick(event: FederatedPointerEvent): void {
    const attributes = this.parsedAttributes as EmployeeNodeAttributes;
    attributes.onToggleReports?.(attributes.employeeId, event);
  }

  private handleProfileClick(event: FederatedPointerEvent): void {
    event.stopPropagation();
    const attributes = this.parsedAttributes as EmployeeNodeAttributes;
    if (attributes.personId) attributes.onViewProfile?.(attributes.personId, event);
  }

  // eslint-disable-next-line max-lines-per-function, complexity -- legacy complexity debt
  override render(attributes: Required<RectStyleProps>, container: Group): void {
    const employee = attributes as EmployeeNodeAttributes;
    const editable = Boolean(employee.selected && employee.onEditPosition);
    const profileEnabled = Boolean(
      employee.selected && !employee.vacant && employee.personId && employee.onViewProfile,
    );
    super.render(attributes, container);
    this.upsert(
      "history-annotation",
      Text,
      employee.historyAnnotation
        ? {
            x: 0,
            y: -ORG_CHART_NODE_HEIGHT / 2 - 12,
            text: `${employee.historyAnnotation === "Added" ? "+" : employee.historyAnnotation === "Removed" ? "−" : "Δ"} ${employee.historyAnnotation}`,
            fill: "#203f9d",
            fontSize: 14,
            fontWeight: 700,
            textAlign: "center",
            pointerEvents: "none",
          }
        : false,
      container,
    );

    this.upsert(
      "name",
      Text,
      {
        x: -ORG_CHART_NODE_WIDTH / 2 + 16,
        y: employee.detailed ? -56 : employee.vacant ? -16 : 0,
        text: displayName(employee),
        fill: employee.textColour,
        fontFamily: "Inter, ui-sans-serif, system-ui, sans-serif",
        fontSize: 16,
        fontWeight: 700,
        textAlign: "left",
        textBaseline: "middle",
        wordWrap: editable && employee.detailed,
        wordWrapWidth: editable && employee.detailed ? EDITABLE_NAME_MAX_WIDTH : undefined,
        maxLines: editable && employee.detailed ? 1 : undefined,
        textOverflow: editable && employee.detailed ? "ellipsis" : undefined,
        pointerEvents: "none",
      },
      container,
    );

    this.upsert(
      "role",
      Text,
      (employee.detailed || employee.vacant) && employee.jobRoleName
        ? {
            x: -ORG_CHART_NODE_WIDTH / 2 + 16,
            y: employee.detailed ? -28 : 12,
            text: truncate(employee.jobRoleName),
            fill: employee.textColour,
            fontFamily: "Inter, ui-sans-serif, system-ui, sans-serif",
            fontSize: 13,
            fontWeight: 600,
            textAlign: "left",
            textBaseline: "middle",
            pointerEvents: "none",
          }
        : false,
      container,
    );

    this.upsert(
      "email",
      Text,
      employee.detailed && !employee.vacant
        ? {
            x: -ORG_CHART_NODE_WIDTH / 2 + 16,
            y: 0,
            text: truncate(employee.email),
            fill: employee.textColour,
            fontFamily: "Inter, ui-sans-serif, system-ui, sans-serif",
            fontSize: 12,
            textAlign: "left",
            textBaseline: "middle",
            pointerEvents: "none",
          }
        : false,
      container,
    );

    this.upsert(
      "supplier",
      Text,
      employee.detailed && !employee.vacant && employee.supplierName
        ? {
            x: ORG_CHART_NODE_WIDTH / 2 - 16,
            y: 28,
            text: truncate(employee.supplierName),
            fill: employee.textColour,
            fontFamily: "Inter, ui-sans-serif, system-ui, sans-serif",
            fontSize: 12,
            textAlign: "right",
            textBaseline: "middle",
            pointerEvents: "none",
          }
        : false,
      container,
    );

    this.upsert(
      "edit-hit-area",
      CanvasRect,
      editable
        ? {
            x: ORG_CHART_NODE_WIDTH / 2 - 48,
            y: -ORG_CHART_NODE_HEIGHT / 2 + 8,
            width: 36,
            height: 36,
            radius: 8,
            fill: "rgba(255, 255, 255, 0.001)",
            cursor: "pointer",
            pointerEvents: "all",
          }
        : false,
      container,
      {
        afterCreate: (shape) => {
          const listener = (event: FederatedPointerEvent): void => this.handleEditClick(event);
          editClickListeners.set(shape, listener);
          shape.addEventListener("click", listener);
        },
        beforeDestroy: (shape) => {
          const listener = editClickListeners.get(shape);
          if (listener) {
            shape.removeEventListener("click", listener);
            editClickListeners.delete(shape);
          }
        },
      },
    );

    this.upsert(
      "edit-icon",
      Text,
      editable
        ? {
            x: ORG_CHART_NODE_WIDTH / 2 - 30,
            y: -ORG_CHART_NODE_HEIGHT / 2 + 26,
            text: "✎",
            fill: employee.textColour,
            fontFamily: "Inter, ui-sans-serif, system-ui, sans-serif",
            fontSize: 20,
            fontWeight: 700,
            textAlign: "center",
            textBaseline: "middle",
            pointerEvents: "none",
          }
        : false,
      container,
    );

    this.upsert(
      "report-affordance",
      Text,
      employee.detailed && employee.reportCount > 0
        ? {
            x: -ORG_CHART_NODE_WIDTH / 2 + 16,
            y: 56,
            text: employee.collapsed ? `Show ${employee.reportCount} reports` : "Hide reports",
            fill: employee.textColour,
            fontFamily: "Inter, ui-sans-serif, system-ui, sans-serif",
            fontSize: 12,
            fontWeight: 700,
            cursor: "pointer",
            textAlign: "left",
            textBaseline: "middle",
          }
        : false,
      container,
      {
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
      },
    );

    this.upsert(
      "profile-hit-area",
      CanvasRect,
      profileEnabled
        ? {
            x: 20,
            y: 42,
            width: 108,
            height: 28,
            radius: 6,
            fill: "rgba(255, 255, 255, 0.001)",
            cursor: "pointer",
            pointerEvents: "all",
          }
        : false,
      container,
      {
        afterCreate: (shape) => {
          const listener = (event: FederatedPointerEvent): void => this.handleProfileClick(event);
          profileClickListeners.set(shape, listener);
          shape.addEventListener("click", listener);
        },
        beforeDestroy: (shape) => {
          const listener = profileClickListeners.get(shape);
          if (listener) {
            shape.removeEventListener("click", listener);
            profileClickListeners.delete(shape);
          }
        },
      },
    );

    this.upsert(
      "profile-label",
      Text,
      profileEnabled
        ? {
            x: ORG_CHART_NODE_WIDTH / 2 - 16,
            y: 56,
            text: "View profile",
            fill: employee.textColour,
            fontFamily: "Inter, ui-sans-serif, system-ui, sans-serif",
            fontSize: 12,
            fontWeight: 700,
            textAlign: "right",
            textBaseline: "middle",
            pointerEvents: "none",
          }
        : false,
      container,
    );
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
