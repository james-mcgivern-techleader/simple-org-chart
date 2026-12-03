package com.jm.simpleorgchart.history;

import static org.assertj.core.api.Assertions.*;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import static org.mockito.Mockito.doAnswer;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

class OrganisationHistoryIntegrityServiceTests extends HistoryReplayTestSupport {
    @MockitoSpyBean OrganisationHistoryStore observedStore;

    @Test void concurrentCommitDoesNotMixLiveStateAndHistorySnapshots() throws Exception {
        var captured=new CountDownLatch(1);var committed=new CountDownLatch(1);var verifier=new AtomicReference<Thread>();
        doAnswer(invocation->{
            var result=invocation.callRealMethod();
            if(Thread.currentThread()==verifier.get()) {
                assertThat(jdbc.queryForObject("SHOW transaction_read_only",String.class)).isEqualTo("on");
                captured.countDown();assertThat(committed.await(10,TimeUnit.SECONDS)).isTrue();
            }
            return result;
        }).when(observedStore).loadCursorSnapshot();
        try(var executor=Executors.newSingleThreadExecutor()) {
            var result=executor.submit(()->{verifier.set(Thread.currentThread());return integrity.verifyCurrent();});
            try {assertThat(captured.await(10,TimeUnit.SECONDS)).isTrue();teams.create(context,"Concurrent","#123456");}
            finally {committed.countDown();}
            var verified=result.get(10,TimeUnit.SECONDS);assertThat(verified.healthy()).isTrue();assertThat(verified.revision()).isZero();
        }
        assertThat(integrity.verifyCurrent().healthy()).isTrue();assertThat(revision()).isEqualTo(1);
    }
    @Test void reportsLiveAndCursorParityFromPublicSetupAndCommandsWithoutWriting() {
        teams.create(context,"One","#123456");location("London");
        var before=current();var cursor=store.loadCursor();var rows=store.pageBeforeRevision(null,200);
        var result=integrity.verifyCurrent();
        assertThat(result.healthy()).isTrue();assertThat(result.issues()).isEmpty();assertThat(result.revision()).isEqualTo(2);
        assertThat(current()).isEqualTo(before);assertThat(store.loadCursor()).isEqualTo(cursor);assertThat(store.pageBeforeRevision(null,200)).isEqualTo(rows);
    }
    @Test void detectsLiveDivergenceAndDoesNotRepairIt() {
        teams.create(context,"One","#123456");jdbc.update("UPDATE team SET name='Unrecorded private edit'");
        var result=integrity.verifyCurrent();assertThat(result.healthy()).isFalse();
        assertThat(result.issues()).contains(OrganisationHistoryDiagnostics.Issue.LIVE_STATE_DIVERGENCE);
        assertThat(result.toString()).doesNotContain("Unrecorded private edit");assertThat(current().teams().getFirst().name()).isEqualTo("Unrecorded private edit");
    }
    @Test void detectsCursorDivergenceWithoutRepair() {
        teams.create(context,"One","#123456");
        jdbc.update("UPDATE organisation_history_cursor SET active_change_set_id=(SELECT id FROM organisation_change_set WHERE revision=0),active_revision=0");
        var before=store.loadCursor();assertThat(integrity.verifyCurrent().issues()).contains(OrganisationHistoryDiagnostics.Issue.CURSOR_DIVERGENCE);
        assertThat(store.loadCursor()).isEqualTo(before);
    }
    @Test void reconstructsUndoRedoAndAbandonedBranchesFromImmutableRelationships() {
        teams.create(context,"One","#123456");var one=latest();teams.create(context,"Two","#654321");var two=latest();
        control(two,false);control(one,false);
        assertThat(replay.rebuildCursor(revision())).isEqualTo(store.loadCursor().orElseThrow());
        control(one,true);
        // The test append helper deliberately clears redo. Reconstruction must recover the next preserved child.
        var rebuilt=replay.rebuildCursor(revision());assertThat(rebuilt.nextRedoChangeSetId()).isEqualTo(two.id());
        jdbc.update("UPDATE organisation_history_cursor SET next_redo_change_set_id=?",two.id());
        control(two,true);assertThat(replay.rebuildCursor(revision())).isEqualTo(store.loadCursor().orElseThrow());
        control(two,false);teams.create(context,"Branch","#abcdef");
        assertThat(replay.rebuildCursor(revision())).isEqualTo(store.loadCursor().orElseThrow());
    }
    @Test void detectsStructurallyValidButWrongLaterCheckpoint() {
        var baseline=current();teams.create(context,"One","#123456");
        store.appendCheckpoint(1,CheckpointReason.PRE_IMPORT,stateCodec.encode(baseline));
        assertThat(integrity.verifyCurrent().issues()).contains(OrganisationHistoryDiagnostics.Issue.CHECKPOINT_DIVERGENCE);
    }
}
