import { fireEvent, screen } from "@testing-library/react";
import { expect, it } from "vitest";
import { renderWithTheme } from "../../test/render";
import { HistoryNonStructuralDiff, historyDiffValue } from "./history-non-structural-diff";
import { diffFixture } from "./history-compare-test-support";
import type { HistoryDiffChange } from "./model";
it("preserves list item boundaries and distinguishes empty text from an empty list", () => {
  const list = (values: string[]) =>
    historyDiffValue({ type: "TEXT_LIST", values, references: [] });
  expect(list(["A, B"])).not.toBe(list(["A", "B"]));
  expect(historyDiffValue({ type: "TEXT", values: [""], references: [] })).not.toBe(list([]));
});
it("renders historical before/after labels and metadata without an image or raw payload", () => {
  const row = diffFixture();
  row.field = "PHOTO";
  row.previous = { type: "ABSENT", values: [], references: [] };
  row.current = { type: "PHOTO_DIGEST", values: ["abcdef"], references: [] };
  renderWithTheme(<HistoryNonStructuralDiff changes={[row]} />);
  expect(screen.getByText(/Alex Before → Alex After/)).toBeInTheDocument();
  expect(screen.getByText(/Photo metadata: abcdef/)).toBeInTheDocument();
  expect(screen.queryByRole("img")).not.toBeInTheDocument();
});
it("groups all supported nonstructural subjects and uses readable field names", () => {
  const fields: HistoryDiffChange["field"][] = [
    "CUSTOM_VALUE",
    "HIDDEN",
    "ROLES",
    "EMAIL",
    "COLOUR",
    "HELP_TEXT",
    "ACTIVE",
    "LINK_URL",
  ];
  const subjects: HistoryDiffChange["subjectType"][] = [
    "person",
    "person",
    "person",
    "person",
    "team",
    "profile-field",
    "option",
    "profile-link",
  ];
  renderWithTheme(
    <HistoryNonStructuralDiff
      changes={fields.map((field, index) => ({
        ...diffFixture(),
        id: String(index),
        field,
        subjectType: subjects[index],
      }))}
    />,
  );
  expect(screen.getByText(/Custom value/)).toBeInTheDocument();
  expect(screen.getByText(/Help text/)).toBeInTheDocument();
  expect(screen.getByRole("region", { name: "Profile field changes" })).toBeInTheDocument();
  expect(screen.getByRole("region", { name: "Option changes" })).toBeInTheDocument();
});
it("bounds the rendered list while exposing all pages and the empty state", () => {
  const view = renderWithTheme(<HistoryNonStructuralDiff changes={[]} />);
  expect(screen.getByText(/No non-structural changes/)).toBeInTheDocument();
  view.rerender(
    <HistoryNonStructuralDiff
      changes={Array.from({ length: 205 }, (_, i) => ({
        ...diffFixture(),
        id: String(i),
        current: { type: "TEXT", values: [`Name ${i}`], references: [] },
      }))}
    />,
  );
  expect(screen.getAllByRole("listitem")).toHaveLength(100);
  fireEvent.click(screen.getByRole("button", { name: "Next changes" }));
  expect(screen.getAllByRole("listitem")).toHaveLength(100);
  fireEvent.click(screen.getByRole("button", { name: "Next changes" }));
  expect(screen.getAllByRole("listitem")).toHaveLength(5);
  expect(screen.getByText(/Name 204/)).toBeInTheDocument();
});
