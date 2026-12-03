import { fireEvent, screen } from "@testing-library/react";
import { expect, it, vi } from "vitest";
import { renderWithTheme } from "../../test/render";
import { HistoryBoundaryPicker } from "./history-boundary-picker";
import { createHistoryDateAdapter } from "./history-date";
import { comparisonFixture } from "./history-compare-test-support";
it("preserves exact default boundary precision and swaps submitted instants", () => {
  const fixture = comparisonFixture();
  const submit = vi.fn();
  renderWithTheme(
    <HistoryBoundaryPicker
      boundaries={{ baseline: fixture.from, latest: fixture.to }}
      adapter={createHistoryDateAdapter("Europe/London")}
      busy={false}
      onCompare={submit}
    />,
  );
  expect(screen.getByLabelText("Previous local date and time")).toHaveValue(
    "2026-01-01T10:00:00.123",
  );
  fireEvent.click(screen.getByRole("button", { name: "Compare dates" }));
  expect(submit).toHaveBeenLastCalledWith(fixture.from.requestedAt, fixture.to.requestedAt);
  fireEvent.click(screen.getByRole("button", { name: "Swap dates" }));
  fireEvent.click(screen.getByRole("button", { name: "Compare dates" }));
  expect(submit).toHaveBeenLastCalledWith(fixture.to.requestedAt, fixture.from.requestedAt);
});
it("converts summer local time and rejects the DST gap instead of normalising it", () => {
  const adapter = createHistoryDateAdapter("Europe/London");
  expect(adapter.candidates("2026-07-01T12:00")).toEqual(["2026-07-01T11:00:00.000Z"]);
  expect(adapter.candidates("2026-03-29T01:30")).toEqual([]);
  expect(adapter.candidates("2026-10-25T01:30")).toEqual([
    "2026-10-25T00:30:00.000Z",
    "2026-10-25T01:30:00.000Z",
  ]);
  expect(adapter.candidates("2026-02-30T12:00")).toEqual([]);
});
it("requires an explicit occurrence in an overlap and blocks gaps", () => {
  const fixture = comparisonFixture();
  const submit = vi.fn();
  renderWithTheme(
    <HistoryBoundaryPicker
      boundaries={{ baseline: fixture.from, latest: fixture.to }}
      adapter={createHistoryDateAdapter("Europe/London")}
      busy={false}
      onCompare={submit}
    />,
  );
  fireEvent.change(screen.getByLabelText("Previous local date and time"), {
    target: { value: "2026-03-29T01:30" },
  });
  expect(screen.getByText(/does not exist/)).toBeInTheDocument();
  expect(screen.getByRole("button", { name: "Compare dates" })).toBeDisabled();
  fireEvent.change(screen.getByLabelText("Previous local date and time"), {
    target: { value: "2026-10-25T01:30" },
  });
  expect(screen.getByRole("button", { name: "Compare dates" })).toBeDisabled();
  fireEvent.change(screen.getByLabelText("Previous occurrence"), {
    target: { value: "2026-10-25T01:30:00.000Z" },
  });
  fireEvent.click(screen.getByRole("button", { name: "Compare dates" }));
  expect(submit).toHaveBeenCalledWith("2026-10-25T01:30:00.000Z", fixture.to.requestedAt);
});
