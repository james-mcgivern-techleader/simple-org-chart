import { fireEvent, screen, within } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";
import { renderWithTheme } from "../../test/render";
import { HistoryLedger } from "./history-ledger";
import { ledgerFixture, redoLedgerFixture } from "./history-ui-test-support";
import { historyDetailFixture, historyIds } from "./test-support";

const props = () => ({
  page: ledgerFixture(),
  busy: false,
  onConfirm: vi.fn(),
  loadDetail: vi.fn().mockResolvedValue({ status: "success", value: historyDetailFixture() }),
  onStale: vi.fn(),
});
describe("HistoryLedger", () => {
  it.each(["CSV_USER_IMPORT", "ORGANISATION_JSON_IMPORT"] as const)(
    "shows the pre-import boundary for %s",
    (source) => {
      const page = ledgerFixture();
      page.items[0].source = source;
      renderWithTheme(<HistoryLedger {...props()} page={page} />);
      expect(screen.getByText("Pre-import snapshot: revision 2")).toBeInTheDocument();
    },
  );
  it("selects only an undo prefix, truncates on uncheck, and reviews execution order", () => {
    renderWithTheme(<HistoryLedger {...props()} />);
    fireEvent.click(screen.getByRole("checkbox", { name: "Select revision 1" }));
    for (const revision of [3, 2, 1])
      expect(screen.getByRole("checkbox", { name: `Select revision ${revision}` })).toBeChecked();
    expect(screen.getByRole("checkbox", { name: "Select revision 0" })).toBeDisabled();
    fireEvent.click(screen.getByRole("checkbox", { name: "Select revision 2" }));
    expect(screen.getByRole("checkbox", { name: "Select revision 1" })).not.toBeChecked();
    fireEvent.click(screen.getByRole("checkbox", { name: "Select revision 1" }));
    fireEvent.click(screen.getByRole("button", { name: "Review undo (3)" }));
    const dialog = screen.getByRole("dialog");
    expect(
      within(dialog)
        .getAllByRole("listitem")
        .map((item) => item.textContent),
    ).toEqual(["Revision 3: Change 3", "Revision 2: Change 2", "Revision 1: Change 1"]);
    expect(dialog).toHaveTextContent(/earlier successes remain/i);
  });
  it("orders redo from the next redo head and excludes abandoned branches", () => {
    const page = redoLedgerFixture();
    renderWithTheme(<HistoryLedger {...props()} page={page} />);
    fireEvent.click(screen.getByRole("radio", { name: "Redo" }));
    fireEvent.click(screen.getByRole("checkbox", { name: "Select revision 3" }));
    fireEvent.click(screen.getByRole("button", { name: "Review redo (3)" }));
    expect(
      within(screen.getByRole("dialog"))
        .getAllByRole("listitem")
        .map((item) => item.textContent),
    ).toEqual(["Revision 1: Change 1", "Revision 2: Change 2", "Revision 3: Change 3"]);
  });
  it("blocks missing heads, abandoned rows and selection past the range limit", () => {
    const page = ledgerFixture();
    page.head.activeChangeSetId = historyIds.key;
    page.items[1].stackStatus = "ABANDONED";
    renderWithTheme(<HistoryLedger {...props()} page={page} />);
    expect(screen.getByText(/No longer redoable/)).toBeInTheDocument();
    for (const checkbox of screen.getAllByRole("checkbox")) expect(checkbox).toBeDisabled();
    expect(screen.getByText(/Load older changes to reach/i)).toBeInTheDocument();
  });
  it("renders local time, immutable attribution and expandable before/new details", async () => {
    renderWithTheme(<HistoryLedger {...props()} />);
    expect(screen.getAllByText("Alex Morgan").length).toBeGreaterThan(0);
    expect(screen.getAllByText(/Administrator edit/).length).toBeGreaterThan(0);
    expect(
      screen.getAllByText(new Date("2026-12-03T12:30:00.123456Z").toLocaleString()).length,
    ).toBeGreaterThan(0);
    fireEvent.click(screen.getByRole("button", { name: "Show details for revision 3" }));
    expect(await screen.findByText("Team changed from Product to Platform")).toBeInTheDocument();
    expect(screen.getByText("Previous: Product")).toBeInTheDocument();
    expect(screen.getByText("New: Platform")).toBeInTheDocument();
  });
});
