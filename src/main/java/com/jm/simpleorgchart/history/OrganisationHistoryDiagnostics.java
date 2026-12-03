package com.jm.simpleorgchart.history;

import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Bounded administrative result: no payload, person data, or exception text. */
public record OrganisationHistoryDiagnostics(long revision, long eventCount, long elapsedMs, Set<Issue> issues) {
    private static final Logger LOG = LoggerFactory.getLogger(OrganisationHistoryDiagnostics.class);
    public enum Issue { CHECKPOINT_FALLBACK, CHECKPOINT_DIVERGENCE, LIVE_STATE_DIVERGENCE, CURSOR_DIVERGENCE, REPLAY_BLOCKED }
    public OrganisationHistoryDiagnostics { issues = Set.copyOf(issues); }
    public boolean healthy() { return issues.isEmpty(); }
    static void log(String operation, String outcome, long revision, long eventCount, long started) {
        LOG.info("operation={} outcome={} revision={} eventCount={} elapsedMs={}",operation,outcome,revision,eventCount,elapsed(started));
    }
    static long elapsed(long started) { return Math.max(0,(System.nanoTime()-started)/1_000_000); }
}
