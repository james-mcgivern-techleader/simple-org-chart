import { useCallback, useEffect, useRef, useState } from "react";
import type { ApiRequest } from "../../auth/session";
import { useSession } from "../../auth/session-context";
import {
  loadHistory,
  loadHistoryDetail,
  loadHistoryRangeReceipt,
  submitHistoryRange,
  type HistoryResult,
} from "./api";
import type { HistoryPage, HistoryRangeReceipt, HistorySummary } from "./model";
import {
  readHistoryRecovery,
  sameHistoryAttempt,
  saveHistoryRecovery,
  type PendingHistoryRange,
} from "./history-recovery";
import type { HistoryOperation } from "./history-selection";

function failureText(result: HistoryResult<unknown>): string {
  if (result.status === "anonymous")
    return "Your session has ended. Sign in again to view history.";
  if (result.status === "access-denied") return "You no longer have permission to access history.";
  if (result.status === "rejected" && result.error.status === 409)
    return "History changed. Refresh and review the current head before trying again.";
  return "We couldn’t load history. Please try again.";
}

function useHistoryPages(request: ApiRequest) {
  const [page, setPage] = useState<HistoryPage | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [viewVersion, setViewVersion] = useState(0);
  const generation = useRef(0);
  const mounted = useRef(true);
  const refresh = useCallback(async () => {
    const current = ++generation.current;
    setViewVersion(current);
    setLoading(true);
    setError(null);
    setPage(null);
    const result = await loadHistory(request);
    if (!mounted.current || generation.current !== current) return;
    setLoading(false);
    if (result.status === "success") setPage(result.value);
    else setError(failureText(result));
  }, [request]);
  useEffect(() => {
    mounted.current = true;
    let active = true;
    void Promise.resolve().then(() => {
      if (active) void refresh();
    });
    return () => {
      active = false;
      mounted.current = false;
    };
  }, [refresh]);
  async function loadMore() {
    if (!page || page.nextBeforeRevision === null || loading) return;
    const current = ++generation.current;
    setLoading(true);
    setError(null);
    const result = await loadHistory(request, page.nextBeforeRevision);
    if (!mounted.current || generation.current !== current) return;
    setLoading(false);
    if (result.status !== "success") {
      setError(failureText(result));
      return;
    }
    if (result.value.head.headToken !== page.head.headToken) {
      setNotice("History changed. Refresh completed; review the current head and select again.");
      await refresh();
      return;
    }
    const ids = new Set(page.items.map((item) => item.id));
    setPage({
      ...result.value,
      items: [...page.items, ...result.value.items.filter((item) => !ids.has(item.id))],
    });
  }
  const stale = () => {
    setNotice("History changed. Refresh completed; review the current head and select again.");
    void refresh();
  };
  return { page, loading, error, notice, viewVersion, refresh, loadMore, stale };
}

function useHistoryRange(request: ApiRequest, actor: string, refresh: () => Promise<void>) {
  const [pending, setPending] = useState<PendingHistoryRange | null>(() =>
    readHistoryRecovery(actor),
  );
  const [receipt, setReceipt] = useState<HistoryRangeReceipt | null>(null);
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState<string | null>(null);
  const [storageWarning, setStorageWarning] = useState(false);
  const running = useRef(false);
  const volatileOwner = useRef<PendingHistoryRange | null>(null);
  const mounted = useRef(true);
  useEffect(() => {
    mounted.current = true;
    return () => {
      mounted.current = false;
    };
  }, []);
  function remember(value: PendingHistoryRange | null, owner: PendingHistoryRange | null) {
    if (!mounted.current) return false;
    const result = saveHistoryRecovery(actor, value, owner);
    if (result.status === "superseded") {
      // An unsuccessful initial storage write leaves recovery only in memory.
      // Keep reconciling that same attempt without writing to an unowned slot.
      if (owner && !result.current && sameHistoryAttempt(owner, volatileOwner.current)) {
        volatileOwner.current = value;
        setPending(value);
        setStorageWarning(value !== null);
        return true;
      }
      volatileOwner.current = null;
      setPending(result.current);
      setReceipt(null);
      setMessage(
        "Recovery changed while this request was running. Review the current recovery before continuing.",
      );
      return false;
    }
    volatileOwner.current = result.status === "unavailable" ? value : null;
    setPending(value);
    setStorageWarning(result.status === "unavailable");
    return true;
  }
  async function accept(
    result: HistoryResult<HistoryRangeReceipt>,
    attempt: PendingHistoryRange,
    readOnly: boolean,
  ) {
    if (!mounted.current) return;
    if (result.status === "success") {
      const next = result.value;
      if (
        !remember(
          next.status === "IN_PROGRESS" ? { ...attempt, receiptId: next.receiptId } : null,
          attempt,
        )
      )
        return;
      setReceipt(next);
      setMessage(null);
      await refresh();
      return;
    }
    if (
      result.status === "indeterminate" ||
      result.status === "failure" ||
      (readOnly && result.status === "rejected")
    ) {
      setMessage(
        "The result is uncertain. Earlier changes may have committed. Recover this same range before starting another.",
      );
    } else if (result.status === "anonymous" || result.status === "access-denied") {
      setMessage(failureText(result));
    } else {
      // A rejected POST is conclusive; a failed GET cannot tell us whether the
      // original command committed and must retain its recovery request.
      if (!remember(null, attempt)) return;
      setMessage(failureText(result));
      await refresh();
    }
  }
  async function execute(attempt: PendingHistoryRange, readOnly = false) {
    if (running.current) return;
    running.current = true;
    setBusy(true);
    setMessage(null);
    let result =
      readOnly && attempt.receiptId
        ? await loadHistoryRangeReceipt(request, attempt.receiptId)
        : await submitHistoryRange(request, attempt.operation, attempt.body, attempt.key);
    if (result.status === "success" && !matchesAttempt(result.value, attempt))
      result = { status: "indeterminate" };
    await accept(result, attempt, readOnly);
    running.current = false;
    if (mounted.current) setBusy(false);
  }
  function confirm(operation: HistoryOperation, entries: HistorySummary[], revision: number) {
    if (running.current || pending || entries.length === 0) return;
    const attempt: PendingHistoryRange = {
      operation,
      body: { expectedRevision: revision, targetChangeSetIds: entries.map((entry) => entry.id) },
      key: crypto.randomUUID(),
      receiptId: null,
    };
    if (!remember(attempt, null)) return;
    setReceipt(null);
    void execute(attempt);
  }
  return {
    pending,
    receipt,
    busy,
    message,
    storageWarning,
    confirm,
    recover: () => pending && void execute(pending),
    retrieve: () => pending && void execute(pending, true),
  };
}

function matchesAttempt(receipt: HistoryRangeReceipt, attempt: PendingHistoryRange): boolean {
  return (
    (!attempt.receiptId || receipt.receiptId === attempt.receiptId) &&
    receipt.operation === attempt.operation.toUpperCase() &&
    receipt.expectedRevision === attempt.body.expectedRevision &&
    receipt.items.length === attempt.body.targetChangeSetIds.length &&
    receipt.items.every(
      (item, index) => item.targetChangeSetId === attempt.body.targetChangeSetIds[index],
    )
  );
}

export function useHistory(actor: string) {
  const { request } = useSession();
  const pages = useHistoryPages(request);
  const range = useHistoryRange(request, actor, pages.refresh);
  return {
    ...pages,
    range,
    loadDetail: useCallback((id: string) => loadHistoryDetail(request, id), [request]),
  };
}
