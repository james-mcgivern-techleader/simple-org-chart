package com.jm.simpleorgchart.history;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.support.TransactionTemplate;
import com.jm.simpleorgchart.history.api.*;

class OrganisationHistoryReadServiceTests extends HistoryReplayTestSupport {
    @Autowired OrganisationHistoryReadService reads;
    @Autowired OrganisationBaselineService baseline;
    @MockitoSpyBean OrganisationHistoryStore observedStore;

    @Test void controlsExposeStrictHeadsDepthsAndAbandonedBranches(){
        teams.create(context,"One","#123456");var one=latest();teams.create(context,"Two","#123456");var two=latest();teams.create(context,"Three","#123456");var three=latest();
        control(three,false);control(two,false);
        var head=reads.head();assertThat(head.undoDepth()).isEqualTo(1);assertThat(head.redoDepth()).isEqualTo(2);assertThat(head.nextRedoChangeSetId()).isEqualTo(two.id());
        var summaries=reads.page(null,50).items();assertThat(summaries.stream().filter(x->x.id().equals(two.id())).findFirst().orElseThrow().redoEligible()).isTrue();
        assertThat(summaries.stream().filter(x->x.id().equals(three.id())).findFirst().orElseThrow().redoEligible()).isFalse();
        controlWithNext(two,three.id());assertThat(reads.head().redoDepth()).isEqualTo(1);assertThat(reads.head().activeChangeSetId()).isEqualTo(two.id());
        teams.create(context,"Branch","#123456");var branch=latest();
        assertThat(reads.head().redoDepth()).isZero();assertThat(reads.head().undoDepth()).isEqualTo(3);
        var abandoned=reads.page(null,50).items().stream().filter(x->x.id().equals(three.id())).findFirst().orElseThrow();
        assertThat(abandoned.stackStatus()).isEqualTo(HistorySummaryResponse.StackStatus.ABANDONED);assertThat(abandoned.redoEligible()).isFalse();
        assertThat(reads.head().activeChangeSetId()).isEqualTo(branch.id());assertThat(reads.head().headToken()).isNotEqualTo(head.headToken());
    }
    private void controlWithNext(StoredOrganisationChangeSet target,UUID next){new TransactionTemplate(transactions).executeWithoutResult(s->{
        var previous=store.loadCursor().orElseThrow();var change=store.appendChangeSet(new OrganisationChangeSetDraft(previous.revision()+1,Instant.now(),owner,"Replay owner",OrganisationChangeKind.REDO,OrganisationChangeSource.REDO,null,null,null,target.parentChangeSetId(),null,target.id(),Map.of()),store.findEvents(target.id()));
        store.updateCursor(previous.revision(),new StoredHistoryCursor(change.revision(),target.id(),next));jdbc.update("UPDATE application_setup SET organisation_revision=? WHERE id=1",change.revision());});}

    @Test void detailControlRecordsUseConcreteEventOrderAndOriginalTarget(){
        teams.create(context,"Before","#123456");var original=latest();control(original,false);var undo=latest();
        var detail=reads.detail(undo.id());assertThat(detail.summary().targetChangeSetId()).isEqualTo(original.id());assertThat(detail.events()).hasSize(1);assertThat(detail.events().getFirst().eventType()).isEqualTo("team.deleted");assertThat(detail.events().getFirst().changes().getFirst().previous().values()).containsExactly("Before");assertThat(detail.head().undoAvailable()).isFalse();assertThat(detail.head().redoAvailable()).isTrue();
    }
    @Test void readSnapshotStaysConsistentAcrossConcurrentOrdinaryCommit() throws Exception {
        teams.create(context,"Initial","#123456");var snapshotRead=new CountDownLatch(1);var committed=new CountDownLatch(1);var once=new AtomicBoolean();
        doAnswer(invocation->{Object result=invocation.callRealMethod();if(Thread.currentThread().getName().equals("history-read-test")&&once.compareAndSet(false,true)){snapshotRead.countDown();if(!committed.await(10,TimeUnit.SECONDS))throw new AssertionError("Concurrent commit missing");}return result;}).when(observedStore).loadCursorSnapshot();
        try(var executor=Executors.newSingleThreadExecutor(r->new Thread(r,"history-read-test"))){
            var pending=executor.submit(()->reads.page(null,50));assertThat(snapshotRead.await(10,TimeUnit.SECONDS)).isTrue();
            try{teams.create(context,"Concurrent","#123456");}finally{committed.countDown();}
            var page=pending.get(10,TimeUnit.SECONDS);assertThat(page.head().revision()).isEqualTo(1);assertThat(page.items()).extracting(HistorySummaryResponse::revision).containsExactly(1L,0L);
            assertThat(reads.head().revision()).isEqualTo(2);
        }
    }
    @Test void unknownContractsAndCursorDivergenceFailExplicitly(){
        teams.create(context,"History","#123456");var change=latest();
        jdbc.update("UPDATE organisation_change_event SET schema_version=2 WHERE change_set_id=?",change.id());
        assertThatThrownBy(()->reads.page(null,50)).isInstanceOf(IllegalStateException.class).hasMessageContaining("unavailable");
        jdbc.update("UPDATE organisation_change_event SET schema_version=1 WHERE change_set_id=?",change.id());
        var baseline=store.findChangeSetAtRevision(0).orElseThrow();jdbc.update("UPDATE organisation_history_cursor SET active_change_set_id=?,active_revision=0 WHERE id=1",baseline.id());
        assertThatThrownBy(()->reads.head()).isInstanceOf(IllegalStateException.class).hasMessageContaining("inconsistent");
    }
    @Test void readBudgetsBoundRelationshipAndEventWork(){
        teams.create(context,"One","#123456");teams.create(context,"Two","#123456");
        var responseFactory=new OrganisationHistoryResponseFactory();
        var changesLimited=new OrganisationHistoryReadService(store,baseline,replay,responseFactory,1,100,10000);
        var eventsLimited=new OrganisationHistoryReadService(store,baseline,replay,responseFactory,100,1,10000);
        var bytesLimited=new OrganisationHistoryReadService(store,baseline,replay,responseFactory,100,100,1);
        new TransactionTemplate(transactions).executeWithoutResult(s->{
            assertThatThrownBy(changesLimited::head).isInstanceOf(IllegalStateException.class).hasMessageContaining("limit");
            assertThatThrownBy(()->eventsLimited.page(null,50)).isInstanceOf(IllegalStateException.class).hasMessageContaining("limit");
            assertThatThrownBy(()->bytesLimited.detail(latest().id())).isInstanceOf(IllegalStateException.class).hasMessageContaining("limit");
        });
    }
}
