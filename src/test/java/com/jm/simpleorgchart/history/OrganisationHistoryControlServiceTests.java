package com.jm.simpleorgchart.history;

import static org.assertj.core.api.Assertions.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;

class OrganisationHistoryControlServiceTests extends HistoryReplayTestSupport {
    @Autowired OrganisationHistoryControlService controls;
    @Autowired com.jm.simpleorgchart.user.UserService people;
    @Autowired com.jm.simpleorgchart.position.PositionService positions;

    HistoryControlCommand command(StoredOrganisationChangeSet target, boolean redo) {
        return new HistoryControlCommand(revision(),target.id(),new OrganisationChangeContext(context.actor(),redo?OrganisationChangeSource.REDO:OrganisationChangeSource.UNDO,UUID.randomUUID(),null,null,target.id()),null);
    }
    @Test void onlyStrictHeadsMoveAndControlsPersistConcreteEventsAtNewRevisions() {
        var baseline=current();teams.create(context,"One","#123456");var one=latest();var afterOne=current();
        teams.create(context,"Two","#abcdef");var two=latest();var afterTwo=current();
        assertThatThrownBy(()->controls.undoOne(command(one,false))).isInstanceOf(HistoryControlConflictException.class);
        assertThat(revision()).isEqualTo(2);
        var result=controls.undoOne(command(two,false));
        assertThat(result.revision()).isEqualTo(3);assertThat(result.changeSetId()).isEqualTo(latest().id());
        assertThat(latest().kind()).isEqualTo(OrganisationChangeKind.UNDO);assertThat(latest().undoesChangeSetId()).isEqualTo(two.id());
        assertThat(store.findEvents(result.changeSetId()).stream().map(codec::decode).toList()).isEqualTo(store.findEvents(two.id()).reversed().stream().map(codec::decode).map(OrganisationHistoryEvent::inverse).toList());
        assertThat(current()).isEqualTo(afterOne);assertThat(replay.stateAt(3)).isEqualTo(afterOne);
        controls.undoOne(command(one,false));assertThat(current()).isEqualTo(baseline);
        assertThatThrownBy(()->controls.redoOne(command(two,true))).isInstanceOf(HistoryControlConflictException.class);
        controls.redoOne(command(one,true));controls.redoOne(command(two,true));
        assertThat(current()).isEqualTo(afterTwo);assertThat(revision()).isEqualTo(6);
        assertThat(latest().redoesChangeSetId()).isEqualTo(two.id());assertThat(integrity.verifyCurrent().healthy()).isTrue();
    }
    @Test void baselineUnknownAndStaleTargetsCannotMutateHistory() {
        var baseline=latest();assertThatThrownBy(()->controls.undoOne(command(baseline,false))).isInstanceOf(HistoryControlConflictException.class);
        teams.create(context,"One","#123456");var target=latest();var stale=command(target,false);teams.create(context,"Two","#abcdef");
        var before=current();assertThatThrownBy(()->controls.undoOne(stale)).isInstanceOf(HistoryControlConflictException.class);
        assertThatThrownBy(()->controls.undoOne(new HistoryControlCommand(revision(),UUID.randomUUID(),new OrganisationChangeContext(context.actor(),OrganisationChangeSource.UNDO,null,null,null,UUID.randomUUID()),null))).isInstanceOf(IllegalArgumentException.class);
        assertThat(current()).isEqualTo(before);assertThat(revision()).isEqualTo(2);
    }
    @Test void committedOrdinaryChangeAbandonsRedoButNoOpAndRollbackPreserveIt() {
        var team=teams.create(context,"One","#123456");var first=latest();teams.replace(context,team.getId(),"Two","#123456");var target=latest();controls.undoOne(command(target,false));
        teams.replace(context,team.getId(),"One","#123456");assertThat(store.loadCursor().orElseThrow().nextRedoChangeSetId()).isEqualTo(target.id());
        assertThatThrownBy(()->new TransactionTemplate(transactions).executeWithoutResult(s->{teams.create(context,"Failed","#123456");throw new IllegalStateException("abort");})).isInstanceOf(IllegalStateException.class);
        assertThat(store.loadCursor().orElseThrow().nextRedoChangeSetId()).isEqualTo(target.id());
        teams.create(context,"Branch","#abcdef");assertThat(store.loadCursor().orElseThrow().nextRedoChangeSetId()).isNull();
        assertThatThrownBy(()->controls.redoOne(command(target,true))).isInstanceOf(HistoryControlConflictException.class);
        assertThat(store.findChangeSet(first.id())).isPresent();assertThat(store.findChangeSet(target.id())).isPresent();
    }
    @Test void eventInsertFailureRollsBackLiveStateRevisionAndCursor() {
        teams.create(context,"Keep","#123456");var target=latest();var before=current();var cursor=store.loadCursor();
        jdbc.execute("ALTER TABLE organisation_change_event ADD CONSTRAINT reject_control_event CHECK (stable_type <> 'team.deleted')");
        try { assertThatThrownBy(()->controls.undoOne(command(target,false))).isInstanceOf(RuntimeException.class);assertThat(current()).isEqualTo(before);assertThat(revision()).isEqualTo(1);assertThat(store.loadCursor()).isEqualTo(cursor); }
        finally { jdbc.execute("ALTER TABLE organisation_change_event DROP CONSTRAINT reject_control_event"); }
        controls.undoOne(command(target,false));assertThat(revision()).isEqualTo(2);
    }
    @Test void selfDemotionAndStaleAuthorizationLeaveHistoryUnchanged() {
        var role=current().jobRoles().getFirst().id();var position=positions.create(context,new com.jm.simpleorgchart.position.PositionCommand(null,null,role));
        var person=people.create(context,new com.jm.simpleorgchart.user.UserCommand("Other","other@example.com",position.getId(),Set.of(com.jm.simpleorgchart.user.UserRole.USER)));
        people.replace(context,person.getId(),new com.jm.simpleorgchart.user.UserCommand("Other","other@example.com",position.getId(),Set.of(com.jm.simpleorgchart.user.UserRole.ADMIN,com.jm.simpleorgchart.user.UserRole.USER)));
        var target=latest();var before=current();long revision=revision();var cursor=store.loadCursor();
        var other=new OrganisationChangeContext(new OrganisationChangeActor(person.getId(),"Other"),OrganisationChangeSource.UNDO,null,null,null,target.id());
        assertThatThrownBy(()->controls.undoOne(new HistoryControlCommand(revision,target.id(),other,null))).isInstanceOf(HistoryControlConflictException.class);
        controls.undoOne(command(target,false));var after=current();var staleAdmin=new OrganisationChangeContext(other.actor(),OrganisationChangeSource.REDO,null,null,null,target.id());
        assertThatThrownBy(()->controls.redoOne(new HistoryControlCommand(revision(),target.id(),staleAdmin,null))).isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
        assertThat(current()).isEqualTo(after);assertThat(revision()).isEqualTo(revision+1);
        controls.redoOne(command(target,true));assertThat(current()).isEqualTo(before);
    }
    @Test void midApplyConstraintAndParityFailuresRollBackEveryFacet() {
        location("London");teams.create(context,"Original","#123456");var team=current().teams().getFirst();
        new TransactionTemplate(transactions).executeWithoutResult(s->{teams.replace(context,team.id(),"Changed","#abcdef");location("Edinburgh");});
        var target=latest();var before=current();var cursor=store.loadCursor();long revision=revision();
        // Team updates are applied first, so the profile failure happens after a live mutation.
        jdbc.execute("ALTER TABLE person_profile ADD CONSTRAINT reject_old_location CHECK (location <> 'London')");
        try{assertThatThrownBy(()->controls.undoOne(command(target,false))).isInstanceOf(HistoryControlConflictException.class);assertThat(current()).isEqualTo(before);assertThat(store.loadCursor()).isEqualTo(cursor);assertThat(revision()).isEqualTo(revision);}
        finally{jdbc.execute("ALTER TABLE person_profile DROP CONSTRAINT reject_old_location");}
        jdbc.execute("CREATE FUNCTION corrupt_control_profile() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN NEW.location='Unexpected'; RETURN NEW; END; $$");
        jdbc.execute("CREATE TRIGGER corrupt_control_profile BEFORE UPDATE ON person_profile FOR EACH ROW EXECUTE FUNCTION corrupt_control_profile()");
        try{assertThatThrownBy(()->controls.undoOne(command(target,false))).isInstanceOf(IllegalStateException.class);assertThat(current()).isEqualTo(before);assertThat(store.loadCursor()).isEqualTo(cursor);assertThat(revision()).isEqualTo(revision);}
        finally{jdbc.execute("DROP TRIGGER corrupt_control_profile ON person_profile");jdbc.execute("DROP FUNCTION corrupt_control_profile()");}
        controls.undoOne(command(target,false));assertThat(revision()).isEqualTo(revision+1);
    }
    @Test void cursorFailureRollsBackDeletionAndVersionFloorTogether() {
        var role=current().jobRoles().getFirst().id();var position=positions.create(context,new com.jm.simpleorgchart.position.PositionCommand(null,null,role));
        var target=latest();var before=current();var cursor=store.loadCursor();long revision=revision();
        jdbc.execute("ALTER TABLE organisation_history_cursor ADD CONSTRAINT reject_control_cursor CHECK (revision="+revision+")");
        try{assertThatThrownBy(()->controls.undoOne(command(target,false))).isInstanceOf(RuntimeException.class);assertThat(current()).isEqualTo(before);assertThat(store.loadCursor()).isEqualTo(cursor);assertThat(revision()).isEqualTo(revision);
            assertThat(jdbc.queryForObject("SELECT count(*) FROM organisation_history_entity_version WHERE entity_type='org_position' AND entity_id=?",Long.class,position.getId())).isZero();assertThat(latest()).isEqualTo(target);}
        finally{jdbc.execute("ALTER TABLE organisation_history_cursor DROP CONSTRAINT reject_control_cursor");}
        controls.undoOne(command(target,false));assertThat(revision()).isEqualTo(revision+1);
    }
    @Test void ordinaryCommitAbandonsEveryRedoEntryEvenAfterUndoingThatNewBranch() {
        teams.create(context,"One","#123456");var one=latest();teams.create(context,"Two","#abcdef");var two=latest();
        controls.undoOne(command(two,false));controls.undoOne(command(one,false));
        teams.create(context,"New branch","#123456");var branch=latest();controls.undoOne(command(branch,false));
        assertThat(store.loadCursor().orElseThrow().nextRedoChangeSetId()).isEqualTo(branch.id());
        for(var abandoned:List.of(one,two))assertThatThrownBy(()->controls.redoOne(command(abandoned,true))).isInstanceOf(HistoryControlConflictException.class);
        assertThat(integrity.verifyCurrent().healthy()).isTrue();
    }
    @Test void noOpControlPreservesTheExistingRedoBranchAndRevision() {
        new TransactionTemplate(transactions).executeWithoutResult(s->{var temporary=teams.create(context,"Transient","#123456");teams.delete(context,temporary.getId());});var target=latest();
        teams.create(context,"Later","#123456");controls.undoOne(command(latest(),false));
        var before=current();var cursor=store.loadCursor();long revision=revision();
        assertThatThrownBy(()->controls.undoOne(command(target,false))).isInstanceOf(HistoryControlConflictException.class);
        assertThat(current()).isEqualTo(before);assertThat(store.loadCursor()).isEqualTo(cursor);assertThat(revision()).isEqualTo(revision);
    }
    @Test void concurrentRequestsForTheSameHeadCommitExactlyOneControl() throws Exception {
        teams.create(context,"Concurrent","#123456");var request=command(latest(),false);var start=new java.util.concurrent.CountDownLatch(1);
        try(var executor=java.util.concurrent.Executors.newFixedThreadPool(2)){
            java.util.concurrent.Callable<Object> task=()->{start.await();try{return controls.undoOne(request);}catch(HistoryControlConflictException conflict){return conflict;}};
            var first=executor.submit(task);var second=executor.submit(task);start.countDown();
            var results=List.of(first.get(15,java.util.concurrent.TimeUnit.SECONDS),second.get(15,java.util.concurrent.TimeUnit.SECONDS));
            assertThat(results.stream().filter(HistoryControlResult.class::isInstance).count()).isEqualTo(1);
            assertThat(results.stream().filter(HistoryControlConflictException.class::isInstance).count()).isEqualTo(1);
        }
        assertThat(revision()).isEqualTo(2);assertThat(store.loadCursor().orElseThrow().nextRedoChangeSetId()).isEqualTo(request.targetChangeSetId());assertThat(integrity.verifyCurrent().healthy()).isTrue();
    }
}
