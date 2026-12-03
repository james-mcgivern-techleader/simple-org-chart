package com.jm.simpleorgchart.history;

import java.util.Set;
import java.util.UUID;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Bounded administrative result: no payload, person data, or exception text. */
public record OrganisationHistoryDiagnostics(long revision, long eventCount, long elapsedMs, Set<Issue> issues) {
    private static final Logger LOG = LoggerFactory.getLogger(OrganisationHistoryDiagnostics.class);
    public enum Issue { CHECKPOINT_FALLBACK, CHECKPOINT_DIVERGENCE, LIVE_STATE_DIVERGENCE, CURSOR_DIVERGENCE, REPLAY_BLOCKED }
    public OrganisationHistoryDiagnostics { issues = Set.copyOf(issues); }
    public boolean healthy() { return issues.isEmpty(); }
    static void log(String operation, String outcome, long revision, long eventCount, long started) {
        log(operation,outcome,revision,eventCount,started,UUID.randomUUID());
    }
    public static void log(String operation,String outcome,long revision,long eventCount,long started,UUID correlation) {
        LOG.info("operation={} outcome={} revision={} eventCount={} elapsedMs={} correlation={}",operation,outcome,revision,eventCount,elapsed(started),correlation);
    }
    public static void logComparison(String outcome,long fromRevision,long toRevision,long count,long started) {
        LOG.info("operation=compare outcome={} revision={} eventCount={} fromRevision={} toRevision={} changeCount={} elapsedMs={} correlation={}",
                outcome,toRevision,count,fromRevision,toRevision,count,elapsed(started),UUID.randomUUID());
    }
    static void logStartupIssue(Issue issue,long revision,long count,long started,UUID correlation) {
        LOG.info("operation=startup_verify outcome=DIVERGENCE revision={} eventCount={} elapsedMs={} correlation={} issue={}",
                revision,count,elapsed(started),correlation,issue.name());
    }
    static void onCompletion(String operation,long revision,long count,long started,UUID correlation) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override public void afterCompletion(int status) {
                log(operation,status==STATUS_COMMITTED?"COMMITTED":"ROLLED_BACK",revision,count,started,correlation);
            }
        });
    }
    static long elapsed(long started) { return Math.max(0,(System.nanoTime()-started)/1_000_000); }
}
