import { act, fireEvent, screen, waitFor } from "@testing-library/react";
import { expect, it, vi } from "vitest";
import type { ApiRequest } from "../../auth/session";
import { renderWithTheme } from "../../test/render";
import { HistoryCompare } from "./history-compare";
import { comparisonFixture } from "./history-compare-test-support";
import { loadHistoryBoundaries, compareHistory } from "./api";
import { parseHistoryComparison } from "./model";
vi.mock("../org-chart/graph", () => ({ OrgChartGraph: () => null }));
function requestFixture(): ApiRequest {
  const fixture = comparisonFixture();
  return vi.fn<ApiRequest>(async (path) => ({
    kind: "success",
    response: Response.json(
      String(path).includes("boundaries")
        ? { baseline: fixture.from, latest: fixture.to }
        : fixture,
    ),
  }));
}
it("loads exact boundary defaults and shows requested/resolved revisions", async () => {
  const request = requestFixture();
  renderWithTheme(<HistoryCompare request={request} />);
  expect(screen.getByRole("progressbar")).toBeInTheDocument();
  expect(await screen.findByText(/Resolved revision 3/)).toBeInTheDocument();
  expect(screen.getAllByText(/Requested:/)).toHaveLength(2);
  expect(screen.getByRole("button", { name: "Swap dates" })).toBeEnabled();
});
it.each(["HISTORY_BEFORE_BASELINE", "HISTORY_INTEGRITY_ERROR", "HISTORY_COMPARISON_LIMIT"])(
  "shows a recoverable %s error",
  async (code) => {
    const fixture = comparisonFixture();
    const request: ApiRequest = async (path) => ({
      kind: "success",
      response: Response.json(
        String(path).includes("boundaries")
          ? { baseline: fixture.from, latest: fixture.to }
          : { status: 503, code, message: "Cannot compare", path: "/api/history/compare" },
        { status: String(path).includes("boundaries") ? 200 : 503 },
      ),
    });
    renderWithTheme(<HistoryCompare request={request} />);
    expect(await screen.findByRole("alert")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Compare dates" })).toBeEnabled();
  },
);
it("shows same revision without inventing changes", async () => {
  const fixture = comparisonFixture();
  fixture.to = fixture.from;
  fixture.diff = { changes: [], changedNodeIds: [] };
  const request: ApiRequest = async (path) => ({
    kind: "success",
    response: Response.json(
      String(path).includes("boundaries")
        ? { baseline: fixture.from, latest: fixture.to }
        : fixture,
    ),
  });
  renderWithTheme(<HistoryCompare request={request} />);
  expect(await screen.findByText(/Both dates resolve to the same revision/)).toBeInTheDocument();
  fireEvent.click(screen.getByRole("button", { name: "Compare dates" }));
});
it("validates generated responses and sends no-store encoded instants", async () => {
  const request = requestFixture();
  expect((await loadHistoryBoundaries(request)).status).toBe("success");
  expect(
    (await compareHistory(request, "2026-01-01T10:00:00.123456Z", "2026-12-03T12:30:00.123456Z"))
      .status,
  ).toBe("success");
  expect(request).toHaveBeenLastCalledWith(
    "/api/history/compare?from=2026-01-01T10%3A00%3A00.123456Z&to=2026-12-03T12%3A30%3A00.123456Z",
    expect.objectContaining({ cache: "no-store", method: "GET" }),
  );
  expect((await compareHistory(request, "invalid", "invalid")).status).toBe("invalid-request");
  const fixture = comparisonFixture();
  expect(parseHistoryComparison({ ...fixture, to: { ...fixture.to, revision: -1 } })).toBeNull();
  expect(
    parseHistoryComparison({
      ...fixture,
      fromChart: {
        ...fixture.fromChart,
        nodes: [{ ...fixture.fromChart.nodes[0], occupancy: "OTHER" }],
      },
    }),
  ).toBeNull();
});
it("rejects contradictory historical references instead of rendering a partial chart", () => {
  const fixture = comparisonFixture();
  expect(
    parseHistoryComparison({ ...fixture, fromChart: { ...fixture.fromChart, rootIds: [] } }),
  ).toBeNull();
  expect(
    parseHistoryComparison({ ...fixture, fromChart: { ...fixture.fromChart, people: [] } }),
  ).toBeNull();
  expect(
    parseHistoryComparison({ ...fixture, fromChart: { ...fixture.fromChart, teams: [] } }),
  ).toBeNull();
  const mismatch = structuredClone(fixture);
  mismatch.fromChart.people[0].positionId = null;
  expect(parseHistoryComparison(mismatch)).toBeNull();
});
it("rejects a successful response belonging to different instants, even within one millisecond", async () => {
  const request = requestFixture();
  expect(
    (await compareHistory(request, "2026-01-01T10:00:00.123457Z", "2026-12-03T12:30:00.123456Z"))
      .status,
  ).toBe("failure");
});
it("discards a late comparison after unmount without changing the replacement view", async () => {
  const fixture = comparisonFixture();
  let finish!: (value: Awaited<ReturnType<ApiRequest>>) => void;
  const request: ApiRequest = async (path) =>
    String(path).includes("boundaries")
      ? { kind: "success", response: Response.json({ baseline: fixture.from, latest: fixture.to }) }
      : new Promise((resolve) => {
          finish = resolve;
        });
  const first = renderWithTheme(<HistoryCompare request={request} />);
  await waitFor(() => expect(finish).toBeDefined());
  first.unmount();
  renderWithTheme(<HistoryCompare request={requestFixture()} />);
  await screen.findByText(/Resolved revision 3/);
  await act(async () =>
    finish({
      kind: "success",
      response: Response.json({ ...fixture, to: { ...fixture.to, revision: 99 } }),
    }),
  );
  expect(screen.queryByText(/Resolved revision 99/)).not.toBeInTheDocument();
});
