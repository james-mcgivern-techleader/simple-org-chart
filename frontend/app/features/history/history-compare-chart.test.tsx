import { fireEvent, screen, within, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { expect, it, vi } from "vitest";
import { renderWithTheme } from "../../test/render";
import { HistoryCompareChart, projectHistoricalChart } from "./history-compare-chart";
import { comparisonFixture, diffFixture } from "./history-compare-test-support";
import { historyIds as ids } from "./test-support";
import { historicalPositionDetails } from "./history-chart-model";
vi.mock("../org-chart/graph", () => ({ OrgChartGraph: () => null }));
it("projects every root with stable position ids, historical labels and vacancies deterministically", () => {
  const { fromChart } = comparisonFixture();
  fromChart.nodes.reverse();
  const roots = projectHistoricalChart(fromChart);
  expect(roots.map((x) => x.id)).toEqual([ids.first, ids.second]);
  expect(roots[0]).toMatchObject({
    occupant: { fullName: "Alex Before" },
    team: { name: "Old team" },
    jobRole: { name: "Engineer" },
  });
  expect(roots[1]).toMatchObject({ occupancy: "VACANT", occupant: null });
});
it("projects a complete 10,000-position chart and its accessible details within one second", () => {
  const chart = comparisonFixture().fromChart;
  chart.people = [];
  chart.nodes = Array.from({ length: 10000 }, (_, i) => ({
    ...chart.nodes[1],
    id: String(i).padStart(5, "0"),
    managerPositionId: i === 0 ? null : "00000",
  }));
  chart.rootIds = ["00000"];
  const started = performance.now();
  const roots = projectHistoricalChart(chart);
  const details = historicalPositionDetails(chart);
  expect(roots[0].reportCount).toBe(9999);
  expect(roots[0].reports.at(-1)?.id).toBe("09999");
  expect(details).toHaveLength(10000);
  expect(performance.now() - started).toBeLessThan(1000);
});
it("allows an added position to be focused without needing a matching historical position", () => {
  const fixture = comparisonFixture();
  fixture.toChart.nodes[1].id = ids.receipt;
  fixture.toChart.rootIds[1] = ids.receipt;
  renderWithTheme(<HistoryCompareChart comparison={fixture} />);
  const next = screen.getByRole("region", { name: "New organisation" });
  expect(within(next).getAllByRole("button", { name: /Focus position/ })[1]).toBeEnabled();
});
it("reveals a matching position hidden by the other panel's search and supports keyboard activation", async () => {
  const user = userEvent.setup();
  renderWithTheme(<HistoryCompareChart comparison={comparisonFixture()} />);
  const previous = screen.getByRole("region", { name: "Previous organisation" });
  const next = screen.getByRole("region", { name: "New organisation" });
  fireEvent.change(within(next).getByLabelText("Search new positions"), {
    target: { value: "missing" },
  });
  expect(within(next).getByText("No positions")).toBeInTheDocument();
  within(previous)
    .getAllByRole("button", { name: /Find matching position/ })[0]
    .focus();
  await user.keyboard("{Enter}");
  await waitFor(() =>
    expect(
      within(next).getAllByRole("button", { name: /Find matching position/ })[0],
    ).toHaveFocus(),
  );
  expect(within(next).getByText(/Alex After/)).toBeInTheDocument();
});
it("distinguishes added and removed nodes and explains structural before and after values", () => {
  const fixture = comparisonFixture();
  fixture.toChart.nodes[1].id = ids.receipt;
  fixture.toChart.rootIds[1] = ids.receipt;
  fixture.diff.changes = (["MANAGER", "TEAM", "JOB_ROLE", "OCCUPANT"] as const).map(
    (field, index) => ({
      ...diffFixture(),
      id: String(index),
      field,
      structural: true,
      subjectType: "position",
      subjectId: ids.first,
      previous: {
        type: "REFERENCE",
        values: [],
        references: [{ id: ids.second, type: "position", displayName: "Previous " + field }],
      },
      current: {
        type: "REFERENCE",
        values: [],
        references: [{ id: ids.receipt, type: "position", displayName: "New " + field }],
      },
    }),
  );
  renderWithTheme(<HistoryCompareChart comparison={fixture} />);
  const previous = screen.getByRole("region", { name: "Previous organisation" }),
    next = screen.getByRole("region", { name: "New organisation" });
  expect(within(previous).getByText(/− Removed/)).toBeInTheDocument();
  expect(within(next).getByText(/\+ Added/)).toBeInTheDocument();
  expect(
    within(previous).getAllByRole("button", { name: /Find matching position/ })[1],
  ).toBeDisabled();
  expect(screen.getByText(/Previous: Previous MANAGER → New: New MANAGER/)).toBeInTheDocument();
  expect(screen.getByText(/Previous: Previous TEAM → New: New TEAM/)).toBeInTheDocument();
  expect(screen.getByText(/Previous: Previous JOB_ROLE → New: New JOB_ROLE/)).toBeInTheDocument();
  expect(screen.getByText(/Previous: Previous OCCUPANT → New: New OCCUPANT/)).toBeInTheDocument();
});
it("renders labelled complete panels and links keyboard focus to the matching position", () => {
  renderWithTheme(<HistoryCompareChart comparison={comparisonFixture()} />);
  const previous = screen.getByRole("region", { name: "Previous organisation" });
  const next = screen.getByRole("region", { name: "New organisation" });
  expect(within(previous).getByText(/Alex Before/)).toBeInTheDocument();
  expect(within(next).getByText(/Alex After/)).toBeInTheDocument();
  expect(within(previous).getByText(/Vacant/)).toBeInTheDocument();
  expect(screen.getByText(/Added.*Removed.*Changed/)).toBeInTheDocument();
  fireEvent.click(within(previous).getAllByRole("button", { name: /Find matching position/ })[0]);
  expect(within(next).getAllByRole("button", { name: /Find matching position/ })[0]).toHaveFocus();
  expect(
    within(previous).getByText(
      /Manager:.*None.*Team:.*Old team.*Role:.*Engineer.*Occupant:.*Alex Before/,
    ),
  ).toBeInTheDocument();
});
