package com.jm.simpleorgchart.history;

import java.util.EnumSet;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/** Independent read-only MVCC snapshot: never joins a caller's dirty or cached persistence context. */
@Service
public class OrganisationHistoryIntegrityService {
    private final OrganisationHistoryStore store;
    private final OrganisationHistoryStateReader reader;
    private final OrganisationHistoryReplayService replay;
    private final TransactionTemplate snapshot;
    public OrganisationHistoryIntegrityService(OrganisationHistoryStore store,OrganisationHistoryStateReader reader,OrganisationHistoryReplayService replay,
            PlatformTransactionManager transactions) {
        this.store=store;this.reader=reader;this.replay=replay;
        snapshot=new TransactionTemplate(transactions);
        snapshot.setReadOnly(true);
        snapshot.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        snapshot.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }
    public OrganisationHistoryDiagnostics verifyCurrent() {
        long started=System.nanoTime();long[] progress={0,0};
        var issues=EnumSet.noneOf(OrganisationHistoryDiagnostics.Issue.class);
        try {
          snapshot.executeWithoutResult(status -> {
            var current=store.loadCursorSnapshot().orElseThrow(()->OrganisationHistoryReplayService.blocked("SETUP_MISSING"));
            long revision=current.organisationRevision();progress[0]=revision;
            var complete=replay.replay(revision,true);progress[1]=complete.eventCount();
            if(!Objects.equals(complete.cursor(),current.cursor()))issues.add(OrganisationHistoryDiagnostics.Issue.CURSOR_DIVERGENCE);
            if(store.pageBeforeRevision(null,1).getFirst().revision()!=revision)issues.add(OrganisationHistoryDiagnostics.Issue.CURSOR_DIVERGENCE);
            if(!complete.state().equals(reader.readSnapshotWithinTransaction()))issues.add(OrganisationHistoryDiagnostics.Issue.LIVE_STATE_DIVERGENCE);
            var accelerated=replay.replay(revision,false);
            if(accelerated.checkpointFallback())issues.add(OrganisationHistoryDiagnostics.Issue.CHECKPOINT_FALLBACK);
            if(!complete.state().equals(accelerated.state()))issues.add(OrganisationHistoryDiagnostics.Issue.CHECKPOINT_DIVERGENCE);
          });
        } catch(RuntimeException exception) {issues.add(OrganisationHistoryDiagnostics.Issue.REPLAY_BLOCKED);}
        OrganisationHistoryDiagnostics.log("verify",issues.isEmpty()?"OK":"DIVERGENCE",progress[0],progress[1],started);
        return new OrganisationHistoryDiagnostics(progress[0],progress[1],OrganisationHistoryDiagnostics.elapsed(started),issues);
    }
}
