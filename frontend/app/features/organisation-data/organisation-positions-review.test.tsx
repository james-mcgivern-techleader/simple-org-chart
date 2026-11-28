import { fireEvent, screen, within } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";
import { renderWithTheme } from "../../test/render";
import {
  preview,
  positionRow,
  positionId,
  managerPositionId,
  unresolvedOccupantPreview,
} from "./fixtures";
import type { OrganisationImportPreview, PositionRow } from "./model";
import { OrganisationPositionsReview } from "./organisation-positions-review";

const occupied = positionRow.after!;
const vacant = { ...occupied, occupantEmail: null, occupantName: null, vacant: true };
const moved: PositionRow[] = [
  { ...positionRow, action: "UPDATE", before: occupied, after: vacant },
  {
    ...positionRow,
    sourceIndex: 1,
    location: "/positions/1",
    action: "UPDATE",
    before: { ...vacant, id: managerPositionId, managerPositionId: null },
    after: { ...occupied, id: managerPositionId, jobRole: "Director", managerPositionId: null },
  },
];
function renderReview(value: OrganisationImportPreview = preview, busy = false) {
  const onBack = vi.fn(),
    onNext = vi.fn(),
    onReplaceJson = vi.fn();
  renderWithTheme(
    <OrganisationPositionsReview
      preview={value}
      busy={busy}
      onBack={onBack}
      onNext={onNext}
      onReplaceJson={onReplaceJson}
    />,
  );
  return { onBack, onNext, onReplaceJson };
}
describe("OrganisationPositionsReview", () => {
  it("shows both sides of an occupant move with explicit vacancy and opaque structural references", () => {
    renderReview({ ...preview, positions: moved });
    const table = screen.getByRole("table", { name: "Positions import review" });
    const rows = within(table).getAllByRole("row").slice(1);
    expect(rows).toHaveLength(2);
    expect(rows[0]).toHaveTextContent(positionId);
    expect(rows[1]).toHaveTextContent(managerPositionId);
    for (const row of rows) {
      expect(row).toHaveTextContent("Update");
      expect(row).toHaveTextContent("Ada");
      expect(row).toHaveTextContent("ada@example.com");
      expect(row).toHaveTextContent("Vacant");
      expect(row).toHaveTextContent("Occupancy changed");
    }
    expect(rows[0]).toHaveTextContent("Job role: Engineer");
    expect(rows[0]).toHaveTextContent("Team: Engineering");
    expect(rows[0]).toHaveTextContent(`Manager position: ${managerPositionId}`);
    expect(rows[1]).toHaveTextContent("Manager position: None");
    expect(screen.getByRole("heading", { name: "Review positions" })).toHaveFocus();
  });
  it("shows create and no-op state without suggesting omitted positions are removed", () => {
    renderReview();
    expect(screen.getByRole("table")).toHaveTextContent("Create");
    expect(screen.getByRole("table")).toHaveTextContent("New position");
    expect(screen.getByText(/omitted positions are retained/i)).toBeInTheDocument();
  });
  it("shows unchanged vacancies and a clear no-op message", () => {
    renderReview({
      ...preview,
      positions: [
        {
          ...positionRow,
          action: "NO_CHANGES",
          before: vacant,
          after: vacant,
          occupancyChanged: false,
        },
      ],
      summary: {
        ...preview.summary,
        createdPositions: 0,
        noChangePositions: 1,
        occupancyChanges: 0,
      },
    });
    expect(screen.getByRole("table")).toHaveTextContent("No changes");
    expect(screen.getByText(/no position changes are proposed/i)).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Continue to confirm" })).toBeEnabled();
  });
  it("keeps blocking issues visible when filtered and disables invalid confirmation", () => {
    renderReview({
      ...preview,
      valid: false,
      confirmable: false,
      issues: [
        {
          code: "PERSON_POSITION_REQUIRED",
          location: "/people/0",
          message: "Every completed person must occupy a position",
        },
      ],
      positions: [
        {
          ...positionRow,
          action: "INVALID",
          before: null,
          after: null,
          occupancyChanged: false,
          issues: [
            {
              code: "INVALID_POSITION_ID",
              location: "/positions/0/id",
              message: "Invalid position UUID",
            },
          ],
        },
      ],
    });
    fireEvent.click(screen.getByRole("button", { name: "Errors only" }));
    expect(screen.getByRole("alert")).toHaveTextContent(
      "Every completed person must occupy a position",
    );
    expect(screen.getByRole("table")).toHaveTextContent("Invalid position UUID");
    expect(screen.getByRole("table")).toHaveTextContent("Unavailable");
    expect(screen.getByRole("button", { name: "Continue to confirm" })).toBeDisabled();
  });
  it("supports navigation and disables it while busy", () => {
    const callbacks = renderReview();
    fireEvent.click(screen.getByRole("button", { name: "Back" }));
    fireEvent.click(screen.getByRole("button", { name: "Continue to confirm" }));
    fireEvent.click(screen.getByRole("button", { name: "Replace JSON" }));
    expect(callbacks.onBack).toHaveBeenCalledOnce();
    expect(callbacks.onNext).toHaveBeenCalledOnce();
    expect(callbacks.onReplaceJson).toHaveBeenCalledOnce();
  });
  it("locks review controls while busy", () => {
    renderReview(preview, true);
    for (const button of screen.getAllByRole("button")) expect(button).toBeDisabled();
  });
});

it("renders a redacted unresolved occupant without treating the position as vacant", () => {
  renderReview(unresolvedOccupantPreview);
  const table = screen.getByRole("table", { name: "Positions import review" });
  expect(table).toHaveTextContent("Occupant unavailable");
  expect(table).toHaveTextContent("Organisation JSON references a person that does not exist");
  expect(table).not.toHaveTextContent("null");
  expect(table).not.toHaveTextContent("Vacant");
  expect(screen.getByRole("button", { name: "Continue to confirm" })).toBeDisabled();
  expect(screen.getByRole("button", { name: "Replace JSON" })).toBeEnabled();
});
