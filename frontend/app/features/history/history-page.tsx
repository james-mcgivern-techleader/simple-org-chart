import { Alert, Box, Button, CircularProgress, Stack, Tab, Tabs, Typography } from "@mui/material";
import { useState } from "react";
import { useSession } from "../../auth/session-context";
import { AdminOnly } from "../../components/admin-only";
import { PageHeader } from "../../components/page-header";
import { HistoryLedger } from "./history-ledger";
import { HistoryRangeProgress } from "./history-range-progress";
import { useHistory } from "./use-history";

function AdminHistoryContent({ actor }: { actor: string }) {
  const history = useHistory(actor);
  const [tab, setTab] = useState("ledger");
  const { range } = history;
  return (
    <Stack spacing={3}>
      <PageHeader
        title="Organisation history"
        description="See who changed the organisation, review earlier values, and undo or redo recent changes."
        primaryAction={
          <Button disabled={history.loading || range.busy} onClick={() => void history.refresh()}>
            Refresh history
          </Button>
        }
      />
      <Tabs value={tab} onChange={(_, value: string) => setTab(value)} aria-label="History views">
        <Tab
          value="ledger"
          label="Ledger"
          id="history-ledger-tab"
          aria-controls="history-ledger-panel"
        />
        <Tab
          value="compare"
          label="Compare"
          id="history-compare-tab"
          aria-controls="history-compare-panel"
        />
      </Tabs>
      <Box
        role="tabpanel"
        id="history-ledger-panel"
        aria-labelledby="history-ledger-tab"
        hidden={tab !== "ledger"}
      >
        <Stack spacing={2.5}>
          <HistoryRangeProgress
            {...range}
            entries={history.page?.items ?? []}
            onRecover={range.recover}
            onRetrieve={range.retrieve}
          />
          {history.notice && <Alert severity="info">{history.notice}</Alert>}
          {history.error && <Alert severity="error">{history.error}</Alert>}
          {history.loading && <CircularProgress aria-label="Loading history" />}
          {history.page && (
            <HistoryLedger
              key={`${history.viewVersion}:${history.page.head.headToken}`}
              page={history.page}
              busy={history.loading || range.busy || range.pending !== null}
              loadDetail={history.loadDetail}
              onStale={history.stale}
              onConfirm={(operation, entries) =>
                range.confirm(operation, entries, history.page!.head.revision)
              }
            />
          )}
          {history.page?.nextBeforeRevision !== null && history.page && (
            <Button
              disabled={history.loading || range.busy}
              onClick={() => void history.loadMore()}
            >
              Load older changes
            </Button>
          )}
        </Stack>
      </Box>
      <Box
        role="tabpanel"
        id="history-compare-panel"
        aria-labelledby="history-compare-tab"
        hidden={tab !== "compare"}
      >
        <Typography>
          Date comparison is coming in the next update. Use the Ledger to inspect previous and new
          values.
        </Typography>
      </Box>
    </Stack>
  );
}
export function HistoryPage() {
  const { session } = useSession();
  return (
    <AdminOnly resourceName="organisation history">
      {session.authenticated && (
        <AdminHistoryContent key={session.user.id} actor={session.user.id} />
      )}
    </AdminOnly>
  );
}
