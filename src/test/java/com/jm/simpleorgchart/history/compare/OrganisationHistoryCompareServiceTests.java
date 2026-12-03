package com.jm.simpleorgchart.history.compare;

import static org.assertj.core.api.Assertions.*;
import java.time.Instant;
import java.sql.Timestamp;
import java.util.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import com.jm.simpleorgchart.PostgresIntegrationTest;
import com.jm.simpleorgchart.history.*;
import com.jm.simpleorgchart.setup.*;
import com.jm.simpleorgchart.team.TeamService;
import com.jm.simpleorgchart.jobrole.JobRoleRequest;
import com.jm.simpleorgchart.user.*;

@SpringBootTest @Sql(scripts="/history/reset-unclaimed.sql")
class OrganisationHistoryCompareServiceTests extends PostgresIntegrationTest {
    @org.springframework.test.context.bean.override.mockito.MockitoSpyBean OrganisationHistoryStore observedStore;
    @Autowired OrganisationHistoryReplayService replay;
    @Autowired tools.jackson.databind.json.JsonMapper json;
    @Autowired OrganisationHistoryStateCodec stateCodec;
    @Autowired OrganisationHistoryBlobStore blobs;
    @Autowired OrganisationHistoryCompareService compare;
    @Autowired OrganisationHistoryStore store;
    @Autowired UserRepository users;
    @Autowired ApplicationSetupService setup;
    @Autowired SetupWorkflowService workflow;
    @Autowired PlatformTransactionManager transactions;
    @Autowired TeamService teams;
    @Autowired JdbcTemplate jdbc;
    UUID owner;OrganisationChangeContext context;
    final Instant start=Instant.parse("2026-01-01T00:00:00Z");
    @BeforeEach void baseline() {
        owner=new TransactionTemplate(transactions).execute(s->{var u=users.save(User.provision("Owner",EmailAddress.of("compare@example.com"),Set.of(UserRole.USER)));setup.claimFirstLogin(u);return u.getId();});
        workflow.createJobRole(owner,new JobRoleRequest("Engineer"));workflow.skipTeam(owner);workflow.completeProfile(owner,new UserProfileCommand("Owner",null,null,UUID.randomUUID(),null));
        context=new OrganisationChangeContext(new OrganisationChangeActor(owner,"Owner"),OrganisationChangeSource.ADMINISTRATOR_EDIT,null,null,null,null);
        teams.create(context,"One","#123456");teams.create(context,"Two","#abcdef");
        for(int i=0;i<3;i++)jdbc.update("UPDATE organisation_change_set SET committed_at=? WHERE revision=?",Timestamp.from(start.plusSeconds(i*10)),i);
    }
    @Test void datesResolveInclusivelyOnceAndPreserveRequestedInstants() {
        var bounds=compare.boundaries();assertThat(bounds.baseline().revision()).isZero();assertThat(bounds.latest().revision()).isEqualTo(2);
        for(var request:List.of(start,start.plusSeconds(9),start.plusSeconds(10),start.plusSeconds(19),start.plusSeconds(20),Instant.now(),start.plusSeconds(100000000))) {
            long revision=request.isBefore(start.plusSeconds(10))?0:request.isBefore(start.plusSeconds(20))?1:2;
            var response=compare.compare(request,request);
            assertThat(response.from().requestedAt()).isEqualTo(request);assertThat(response.to()).isEqualTo(response.from());
            assertThat(response.from().revision()).isEqualTo(revision);assertThat(response.from().committedAt()).isEqualTo(start.plusSeconds(revision*10));
            assertThat(response.diff().changes()).isEmpty();assertThat(response.fromChart()).isEqualTo(response.toChart());
            assertThat(response.fromChart().nodes()).hasSize(1);assertThat(response.fromChart().people()).extracting(p->p.fullName()).containsExactly("Owner");
            assertThat(response.fromChart().rootIds()).containsExactly(response.fromChart().nodes().getFirst().id());
        }
        assertThat(compare.compare(start.plusSeconds(10).minusNanos(1),start.plusSeconds(10)).from().revision()).isZero();
    }
    @Test void preBaselineIsUnavailableAndReverseDateOrderIsAllowed() {
        assertThatThrownBy(()->compare.compare(start.minusNanos(1),start)).isInstanceOf(HistoryComparisonException.class).hasMessage("HISTORY_BEFORE_BASELINE");
        var forward=compare.compare(start,start.plusSeconds(20));var reverse=compare.compare(start.plusSeconds(20),start);
        assertThat(forward.fromChart()).isEqualTo(reverse.toChart());assertThat(forward.toChart()).isEqualTo(reverse.fromChart());
        assertThat(forward.toChart().teams()).extracting(t->t.name()).containsExactlyInAnyOrder("One","Two");
    }
    @Test void corruptHistoryNeverReturnsAPartialChart() {
        jdbc.update("UPDATE organisation_change_event SET schema_version=99");
        assertThatThrownBy(()->compare.compare(start,start.plusSeconds(20))).isInstanceOf(HistoryComparisonException.class).hasMessage("HISTORY_INTEGRITY_ERROR");
    }
    @Test void snapshotCannotMixSidesWhenAnotherChangeCommitsBetweenResolutions() throws Exception {
        var captured=new java.util.concurrent.CountDownLatch(1);var committed=new java.util.concurrent.CountDownLatch(1);var once=new java.util.concurrent.atomic.AtomicBoolean();
        org.mockito.Mockito.doAnswer(invocation->{var result=invocation.callRealMethod();if(Thread.currentThread().getName().equals("compare-snapshot")&&once.compareAndSet(false,true)){
            assertThat(jdbc.queryForObject("SHOW transaction_isolation",String.class)).isEqualTo("repeatable read");assertThat(jdbc.queryForObject("SHOW transaction_read_only",String.class)).isEqualTo("on");
            captured.countDown();if(!committed.await(10,java.util.concurrent.TimeUnit.SECONDS))throw new AssertionError("Concurrent commit missing");}return result;}).when(observedStore).findAtOrBefore(org.mockito.ArgumentMatchers.any());
        try(var executor=java.util.concurrent.Executors.newSingleThreadExecutor(r->new Thread(r,"compare-snapshot"))) {
            var pending=executor.submit(()->compare.compare(start.plusSeconds(100000000),start.plusSeconds(100000001)));assertThat(captured.await(10,java.util.concurrent.TimeUnit.SECONDS)).isTrue();
            try{teams.create(context,"Concurrent","#654321");}finally{committed.countDown();}
            var response=pending.get(10,java.util.concurrent.TimeUnit.SECONDS);assertThat(response.from().revision()).isEqualTo(2);assertThat(response.to().revision()).isEqualTo(2);assertThat(response.diff().changes()).isEmpty();assertThat(response.toChart().teams()).extracting(t->t.name()).doesNotContain("Concurrent");
            assertThat(compare.boundaries().latest().revision()).isEqualTo(3);
        }
    }
    @Test void responseAndEntityBudgetsFailExplicitlyWithoutPartialResults() {
        for(var limited:List.of(new OrganisationHistoryCompareService(store,replay,json,1,5000000,16777216,20000),new OrganisationHistoryCompareService(store,replay,json,50000,5000000,100,20000)))
            assertThatThrownBy(()->limited.compare(start,start.plusSeconds(20))).isInstanceOf(HistoryComparisonException.class).hasMessage("HISTORY_COMPARISON_LIMIT");
    }
    @Test void configurationCannotExceedThePublicV1ContractBounds() {
        assertThatThrownBy(()->new OrganisationHistoryCompareService(store,replay,json,50001,5000000,16777216,20000)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(()->new OrganisationHistoryCompareService(store,replay,json,50000,5000000,16777217,20000)).isInstanceOf(IllegalArgumentException.class);
    }
    @Test void replayResourceFailuresUseTheSanitizedComparisonLimitCode() {
        for(var limitedReplay:List.of(new OrganisationHistoryReplayService(store,stateCodec,blobs,1,100,67108864,10000),new OrganisationHistoryReplayService(store,stateCodec,blobs,100,1,67108864,10000),new OrganisationHistoryReplayService(store,stateCodec,blobs,100,100,1,10000))) {
            var limited=new OrganisationHistoryCompareService(store,limitedReplay,json,50000,5000000,16777216,20000);
            assertThatThrownBy(()->limited.compare(start,start.plusSeconds(20))).isInstanceOf(HistoryComparisonException.class).hasMessage("HISTORY_COMPARISON_LIMIT");
        }
    }
    @Test void equalCommitTimestampsResolveToTheHighestRevision() {
        jdbc.update("UPDATE organisation_change_set SET committed_at=? WHERE revision=1",Timestamp.from(start.plusSeconds(20)));
        var result=compare.compare(start.plusSeconds(20).minusNanos(1),start.plusSeconds(20));
        assertThat(result.from().revision()).isZero();assertThat(result.to().revision()).isEqualTo(2);
    }
}
