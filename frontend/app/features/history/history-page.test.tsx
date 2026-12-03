import { act, fireEvent, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter } from "react-router";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import type { ApiRequest } from "../../auth/session";
import { renderWithTheme } from "../../test/render";
import { HistoryPage } from "./history-page";
import { comparisonFixture } from "./history-compare-test-support";
import { ledgerFixture } from "./history-ui-test-support";
import { historyDetailFixture, historyIds, historyReceiptFixture } from "./test-support";

const sessionContext = vi.hoisted(() => ({ useSession: vi.fn() }));
vi.mock("../../auth/session-context", () => sessionContext);
// Canvas rendering is covered by graph.test; this suite exercises route/session/client integration.
vi.mock("../org-chart/graph", () => ({ OrgChartGraph: () => null }));
const request = vi.fn<ApiRequest>();
const admin = {
  authenticated: true,
  profileComplete: true,
  user: {
    id: historyIds.actor,
    fullName: "Alex Morgan",
    email: "alex@example.com",
    roles: ["USER", "ADMIN"],
  },
};
function json(value: unknown) {
  return {
    kind: "success" as const,
    response: new Response(JSON.stringify(value), { status: 200 }),
  };
}
function renderPage() {
  return renderWithTheme(
    <MemoryRouter>
      <HistoryPage />
    </MemoryRouter>,
  );
}
beforeEach(() => {
  sessionStorage.clear();
  request.mockReset();
  sessionContext.useSession.mockReturnValue({ session: admin, request });
  request.mockImplementation(async (path) =>
    json(String(path).includes(historyIds.third) ? historyDetailFixture() : ledgerFixture()),
  );
});
afterEach(() => vi.restoreAllMocks());
describe("HistoryPage", () => {
  it("compares through the shared client without losing the Ledger selection", async () => {
    const comparison = comparisonFixture();
    request.mockImplementation(async (path) =>
      json(
        String(path).includes("boundaries")
          ? { baseline: comparison.from, latest: comparison.to }
          : String(path).includes("compare?")
            ? comparison
            : ledgerFixture(),
      ),
    );
    renderPage();
    await screen.findByText("Change 3");
    fireEvent.click(screen.getByRole("checkbox", { name: "Select revision 1" }));
    fireEvent.click(screen.getByRole("tab", { name: "Compare" }));
    await screen.findByText(/Resolved revision 3/);
    fireEvent.click(screen.getByRole("tab", { name: "Ledger" }));
    expect(screen.getByRole("checkbox", { name: "Select revision 1" })).toBeChecked();
    expect(screen.getByRole("button", { name: "Review undo (3)" })).toBeEnabled();
    expect(request.mock.calls.every(([, init]) => init?.method === "GET")).toBe(true);
  });
  it.each([{ authenticated: false }, { ...admin, user: { ...admin.user, roles: ["USER"] } }])(
    "guards direct access without requesting private history",
    (session) => {
      sessionContext.useSession.mockReturnValue({ session, request });
      renderPage();
      expect(screen.getByRole("heading", { name: "Access denied" })).toBeInTheDocument();
      expect(request).not.toHaveBeenCalled();
    },
  );
  it("exposes keyboard tabs and the comparison view", async () => {
    const user = userEvent.setup();
    renderPage();
    await screen.findByText("Change 3");
    screen.getByRole("tab", { name: "Ledger" }).focus();
    await user.keyboard("{ArrowRight}{Enter}");
    expect(screen.getByRole("tabpanel")).toHaveTextContent(/Compare organisation dates/i);
    await user.keyboard("{ArrowLeft}{Enter}");
    expect(screen.getByRole("table", { name: "Organisation change history" })).toBeInTheDocument();
  });
  it("submits the exact ordered range once and retains completed/failed/unstarted results", async () => {
    request.mockImplementation(async (_path, init) =>
      json(init?.method === "POST" ? historyReceiptFixture() : ledgerFixture()),
    );
    renderPage();
    await screen.findByText("Change 3");
    fireEvent.click(screen.getByRole("checkbox", { name: "Select revision 1" }));
    fireEvent.click(screen.getByRole("button", { name: "Review undo (3)" }));
    fireEvent.click(screen.getByRole("button", { name: "Confirm undo" }));
    expect(await screen.findByText(/1 completed, 1 failed, 1 unstarted/)).toBeInTheDocument();
    expect(screen.getByText("This change cannot safely be applied")).toBeInTheDocument();
    const posts = request.mock.calls.filter(([, init]) => init?.method === "POST");
    expect(posts).toHaveLength(1);
    expect(JSON.parse(posts[0][1]!.body as string)).toEqual({
      expectedRevision: 3,
      targetChangeSetIds: [historyIds.third, historyIds.second, historyIds.first],
    });
    expect(new Headers(posts[0][1]!.headers).get("Idempotency-Key")).toMatch(/^[0-9a-f-]{36}$/);
  });
  it("reuses the same request/key after a lost response and reload, without automatic POST", async () => {
    request.mockImplementation(async (_path, init) => {
      if (init?.method === "POST") throw new Error("offline");
      return json(ledgerFixture());
    });
    const view = renderPage();
    await screen.findByText("Change 3");
    fireEvent.click(screen.getByRole("checkbox", { name: "Select revision 1" }));
    fireEvent.click(screen.getByRole("button", { name: "Review undo (3)" }));
    fireEvent.click(screen.getByRole("button", { name: "Confirm undo" }));
    await screen.findByRole("button", { name: "Recover range" });
    const first = request.mock.calls.find(([, init]) => init?.method === "POST")!;
    view.unmount();
    request.mockImplementation(async (_path, init) =>
      json(init?.method === "POST" ? historyReceiptFixture() : ledgerFixture()),
    );
    renderPage();
    await screen.findByText("Change 3");
    expect(request.mock.calls.filter(([, init]) => init?.method === "POST")).toHaveLength(1);
    fireEvent.click(screen.getByRole("button", { name: "Recover range" }));
    await screen.findByText(/1 completed, 1 failed, 1 unstarted/);
    const second = request.mock.calls.filter(([, init]) => init?.method === "POST")[1];
    expect(second[1]!.body).toBe(first[1]!.body);
    expect(new Headers(second[1]!.headers).get("Idempotency-Key")).toBe(
      new Headers(first[1]!.headers).get("Idempotency-Key"),
    );
  });
  it("clears selection on a newer head returned during pagination", async () => {
    const page = ledgerFixture();
    page.nextBeforeRevision = 1;
    request.mockImplementation(async (path) => {
      if (String(path).includes("beforeRevision"))
        return json({
          ...ledgerFixture(),
          head: { ...page.head, revision: 4, headToken: "revision-4" },
        });
      return json(page);
    });
    renderPage();
    await screen.findByText("Change 3");
    fireEvent.click(screen.getByRole("checkbox", { name: "Select revision 2" }));
    fireEvent.click(screen.getByRole("button", { name: "Load older changes" }));
    await screen.findByText(/History changed.*review/i);
    expect(screen.queryByRole("button", { name: "Review undo (2)" })).not.toBeInTheDocument();
  });
  it.each(["FAILED", "IN_PROGRESS"] as const)(
    "preserves B recovery after unmounting A, recovering A and receiving a late %s for A",
    async (lateStatus) => {
      let finishA!: (value: Awaited<ReturnType<ApiRequest>>) => void;
      let failB!: (reason: Error) => void;
      let posts = 0;
      request.mockImplementation(async (_path, init) => {
        if (init?.method !== "POST") return json(ledgerFixture());
        posts++;
        if (posts === 1)
          return new Promise((resolve) => {
            finishA = resolve;
          });
        if (posts === 2) return json(historyReceiptFixture());
        if (posts === 3)
          return new Promise((_resolve, reject) => {
            failB = reject;
          });
        throw new Error("B remains uncertain");
      });
      const firstView = renderPage();
      await screen.findByText("Change 3");
      fireEvent.click(screen.getByRole("checkbox", { name: "Select revision 1" }));
      fireEvent.click(screen.getByRole("button", { name: "Review undo (3)" }));
      fireEvent.click(screen.getByRole("button", { name: "Confirm undo" }));
      firstView.unmount();

      const recoveredView = renderPage();
      await screen.findByText("Change 3");
      fireEvent.click(screen.getByRole("button", { name: "Recover range" }));
      await screen.findByText(/1 completed, 1 failed, 1 unstarted/);
      await waitFor(() =>
        expect(screen.getByRole("checkbox", { name: "Select revision 2" })).toBeEnabled(),
      );
      fireEvent.click(screen.getByRole("checkbox", { name: "Select revision 2" }));
      fireEvent.click(screen.getByRole("button", { name: "Review undo (2)" }));
      fireEvent.click(screen.getByRole("button", { name: "Confirm undo" }));
      const submitted = request.mock.calls.filter(([, init]) => init?.method === "POST");
      const attemptB = submitted[2][1]!;
      expect(attemptB.body).not.toBe(submitted[0][1]!.body);
      expect(new Headers(attemptB.headers).get("Idempotency-Key")).not.toBe(
        new Headers(submitted[0][1]!.headers).get("Idempotency-Key"),
      );

      const lateReceipt = historyReceiptFixture();
      if (lateStatus === "IN_PROGRESS") {
        lateReceipt.status = "IN_PROGRESS";
        lateReceipt.failedCount = 0;
        lateReceipt.unstartedCount = 2;
        lateReceipt.items[1] = {
          ...lateReceipt.items[1],
          status: "UNSTARTED",
          failureCode: null,
          failureMessage: null,
        };
      }
      await act(async () => finishA(json(lateReceipt)));
      await act(async () => failB(new Error("B response lost")));
      await screen.findByRole("button", { name: "Recover range" });
      recoveredView.unmount();

      renderPage();
      await screen.findByText("Change 3");
      fireEvent.click(await screen.findByRole("button", { name: "Recover range" }));
      await screen.findByText(/result is uncertain/i);
      const retryB = request.mock.calls.filter(([, init]) => init?.method === "POST")[3][1]!;
      expect(retryB.body).toBe(attemptB.body);
      expect(new Headers(retryB.headers).get("Idempotency-Key")).toBe(
        new Headers(attemptB.headers).get("Idempotency-Key"),
      );
    },
  );
  it("reconciles a stale mounted response to the newer recovery owner", async () => {
    let finishA!: (value: Awaited<ReturnType<ApiRequest>>) => void;
    request.mockImplementation(async (_path, init) =>
      init?.method === "POST"
        ? new Promise((resolve) => {
            finishA = resolve;
          })
        : json(ledgerFixture()),
    );
    const view = renderPage();
    await screen.findByText("Change 3");
    fireEvent.click(screen.getByRole("checkbox", { name: "Select revision 1" }));
    fireEvent.click(screen.getByRole("button", { name: "Review undo (3)" }));
    fireEvent.click(screen.getByRole("button", { name: "Confirm undo" }));
    const newer = {
      operation: "undo",
      body: { expectedRevision: 4, targetChangeSetIds: [historyIds.second] },
      key: historyIds.key,
      receiptId: null,
    };
    const storageKey = `organisation-history-range:${historyIds.actor}`;
    sessionStorage.setItem(storageKey, JSON.stringify(newer));
    await act(async () => finishA(json(historyReceiptFixture())));
    expect(JSON.parse(sessionStorage.getItem(storageKey)!)).toEqual(newer);
    expect(await screen.findByRole("button", { name: "Recover range" })).toBeEnabled();
    expect(screen.queryByText(/1 completed, 1 failed, 1 unstarted/)).not.toBeInTheDocument();
    view.unmount();
    request.mockImplementation(async (_path, init) => {
      if (init?.method === "POST") throw new Error("Still uncertain");
      return json(ledgerFixture());
    });
    renderPage();
    await screen.findByText("Change 3");
    fireEvent.click(screen.getByRole("button", { name: "Recover range" }));
    await screen.findByText(/result is uncertain/i);
    const retry = request.mock.calls.filter(([, init]) => init?.method === "POST")[1][1]!;
    expect(JSON.parse(retry.body as string)).toEqual(newer.body);
    expect(new Headers(retry.headers).get("Idempotency-Key")).toBe(newer.key);
  });
  it("keeps the known receipt when the original recovery write failed", async () => {
    vi.spyOn(Storage.prototype, "setItem").mockImplementationOnce(() => {
      throw new Error("Storage unavailable");
    });
    request.mockImplementation(async (_path, init) =>
      json(init?.method === "POST" ? historyReceiptFixture() : ledgerFixture()),
    );
    renderPage();
    await screen.findByText("Change 3");
    fireEvent.click(screen.getByRole("checkbox", { name: "Select revision 1" }));
    fireEvent.click(screen.getByRole("button", { name: "Review undo (3)" }));
    fireEvent.click(screen.getByRole("button", { name: "Confirm undo" }));
    expect(await screen.findByText(/1 completed, 1 failed, 1 unstarted/)).toBeInTheDocument();
    expect(sessionStorage.getItem(`organisation-history-range:${historyIds.actor}`)).toBeNull();
  });
  it("renders loading, retryable load errors and an empty ledger", async () => {
    let resolve!: (value: Awaited<ReturnType<ApiRequest>>) => void;
    request.mockImplementation(
      () =>
        new Promise((r) => {
          resolve = r;
        }),
    );
    renderPage();
    expect(screen.getByRole("progressbar", { name: "Loading history" })).toBeInTheDocument();
    await waitFor(() => expect(request).toHaveBeenCalledTimes(1));
    await act(async () =>
      resolve({ kind: "success", response: new Response("bad", { status: 500 }) }),
    );
    expect(await screen.findByRole("alert")).toHaveTextContent(/load history/i);
    request.mockResolvedValue(json({ ...ledgerFixture(), items: [] }));
    fireEvent.click(screen.getByRole("button", { name: "Refresh history" }));
    expect(await screen.findByText("No history entries found.")).toBeInTheDocument();
  });
  it("retrieves a durable in-progress receipt without another POST and retains recovery after a failed GET", async () => {
    const inProgress = historyReceiptFixture();
    inProgress.status = "IN_PROGRESS";
    inProgress.failedCount = 0;
    inProgress.unstartedCount = 2;
    inProgress.items[1] = {
      ...inProgress.items[1],
      status: "UNSTARTED",
      failureCode: null,
      failureMessage: null,
    };
    let reads = 0;
    request.mockImplementation(async (path, init) => {
      if (init?.method === "POST") return json(inProgress);
      if (String(path).includes("/ranges/")) {
        reads++;
        return reads === 1
          ? {
              kind: "success",
              response: new Response(
                JSON.stringify({
                  code: "HISTORY_NOT_FOUND",
                  message: "Not found",
                  status: 404,
                  fieldErrors: {},
                }),
                { status: 404 },
              ),
            }
          : json(historyReceiptFixture());
      }
      return json(ledgerFixture());
    });
    renderPage();
    await screen.findByText("Change 3");
    fireEvent.click(screen.getByRole("checkbox", { name: "Select revision 1" }));
    fireEvent.click(screen.getByRole("button", { name: "Review undo (3)" }));
    fireEvent.click(screen.getByRole("button", { name: "Confirm undo" }));
    await screen.findByRole("button", { name: "Check receipt" });
    fireEvent.click(screen.getByRole("button", { name: "Check receipt" }));
    await waitFor(() =>
      expect(screen.getByRole("button", { name: "Check receipt" })).toBeEnabled(),
    );
    fireEvent.click(screen.getByRole("button", { name: "Check receipt" }));
    await screen.findByText(/1 completed, 1 failed, 1 unstarted/);
    expect(request.mock.calls.filter(([, init]) => init?.method === "POST")).toHaveLength(1);
  });
  it("does not accept an unrelated receipt when checking a known range", async () => {
    const inProgress = historyReceiptFixture();
    inProgress.status = "IN_PROGRESS";
    inProgress.failedCount = 0;
    inProgress.unstartedCount = 2;
    inProgress.items[1] = {
      ...inProgress.items[1],
      status: "UNSTARTED",
      failureCode: null,
      failureMessage: null,
    };
    request.mockImplementation(async (path, init) =>
      json(
        init?.method === "POST"
          ? inProgress
          : String(path).includes("/ranges/")
            ? { ...historyReceiptFixture(), receiptId: historyIds.key }
            : ledgerFixture(),
      ),
    );
    renderPage();
    await screen.findByText("Change 3");
    fireEvent.click(screen.getByRole("checkbox", { name: "Select revision 1" }));
    fireEvent.click(screen.getByRole("button", { name: "Review undo (3)" }));
    fireEvent.click(screen.getByRole("button", { name: "Confirm undo" }));
    await screen.findByRole("button", { name: "Check receipt" });
    fireEvent.click(screen.getByRole("button", { name: "Check receipt" }));
    expect(await screen.findByText(/result is uncertain/i)).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Resume range" })).toBeEnabled();
  });
  it("does not submit twice while a confirmed range is pending", async () => {
    let resolve!: (value: Awaited<ReturnType<ApiRequest>>) => void;
    request.mockImplementation(async (_path, init) =>
      init?.method === "POST"
        ? new Promise((r) => {
            resolve = r;
          })
        : json(ledgerFixture()),
    );
    renderPage();
    await screen.findByText("Change 3");
    fireEvent.click(screen.getByRole("checkbox", { name: "Select revision 1" }));
    fireEvent.click(screen.getByRole("button", { name: "Review undo (3)" }));
    const confirm = screen.getByRole("button", { name: "Confirm undo" });
    fireEvent.click(confirm);
    fireEvent.click(confirm);
    expect(
      await screen.findByRole("progressbar", { name: "Executing history range" }),
    ).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Review undo (0)" })).toBeDisabled();
    expect(screen.getByRole("radio", { name: "Undo" })).toBeDisabled();
    expect(request.mock.calls.filter(([, init]) => init?.method === "POST")).toHaveLength(1);
    await act(async () => resolve(json(historyReceiptFixture())));
    await screen.findByText(/1 completed, 1 failed, 1 unstarted/);
  });
  it("merges pages without duplicates and clears selection when detail finds a newer head", async () => {
    const first = ledgerFixture();
    first.items = first.items.slice(0, 2);
    first.nextBeforeRevision = 2;
    request.mockImplementation(async (path) =>
      String(path).includes("beforeRevision")
        ? json({ ...ledgerFixture(), items: ledgerFixture().items.slice(1) })
        : String(path).includes(historyIds.third)
          ? json({
              ...historyDetailFixture(),
              head: { ...first.head, revision: 4, headToken: "revision-4" },
            })
          : json(first),
    );
    renderPage();
    await screen.findByText("Change 3");
    fireEvent.click(screen.getByRole("button", { name: "Load older changes" }));
    await screen.findByText("Change 1");
    expect(screen.getAllByRole("checkbox")).toHaveLength(4);
    fireEvent.click(screen.getByRole("checkbox", { name: "Select revision 2" }));
    fireEvent.click(screen.getByRole("button", { name: "Show details for revision 3" }));
    await screen.findByText(/History changed.*review/);
    expect(screen.getByRole("button", { name: "Review undo (0)" })).toBeDisabled();
  });
  it("does not expose another administrator's saved recovery and rejects malformed recovery", async () => {
    sessionStorage.setItem(
      `organisation-history-range:${historyIds.first}`,
      JSON.stringify({
        operation: "undo",
        body: { expectedRevision: 3, targetChangeSetIds: [historyIds.third] },
        key: historyIds.key,
        receiptId: null,
      }),
    );
    sessionStorage.setItem(`organisation-history-range:${historyIds.actor}`, "invalid json");
    renderPage();
    await screen.findByText("Change 3");
    expect(screen.queryByRole("button", { name: "Recover range" })).not.toBeInTheDocument();
    expect(screen.getByRole("checkbox", { name: "Select revision 3" })).toBeEnabled();
  });
});
