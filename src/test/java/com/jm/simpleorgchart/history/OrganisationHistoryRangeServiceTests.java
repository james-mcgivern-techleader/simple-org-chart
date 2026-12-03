package com.jm.simpleorgchart.history;

import static org.assertj.core.api.Assertions.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class OrganisationHistoryRangeServiceTests extends HistoryReplayTestSupport {
    @Autowired OrganisationHistoryRangeService ranges;
    @Autowired OrganisationHistoryRangeItemExecutor items;
    @Autowired OrganisationHistoryRangeTransactions receipts;

    HistoryRangeCommand command(long revision, UUID... targets) { return new HistoryRangeCommand(owner,revision,List.of(targets),UUID.randomUUID()); }

    @Test void contiguousUndoAndRedoCommitEachItemAndRetryReturnsTheSameReceipt() {
        var baseline=current();teams.create(context,"First","#123456");var first=latest();teams.create(context,"Second","#abcdef");var second=latest();var after=current();
        var request=command(2,second.id(),first.id());var receipt=ranges.undoRange(request);
        assertThat(receipt.status()).isEqualTo(HistoryRangeReceipt.Status.COMPLETED);
        assertThat(receipt.completedCount()).isEqualTo(2);assertThat(receipt.unstartedCount()).isZero();assertThat(receipt.head().revision()).isEqualTo(4);
        assertThat(receipt.items()).extracting(HistoryRangeReceipt.Item::resultingRevision).containsExactly(3L,4L);
        assertThat(receipt.items()).extracting(HistoryRangeReceipt.Item::targetChangeSetId).containsExactly(second.id(),first.id());
        assertThat(current()).isEqualTo(baseline);assertThat(ranges.undoRange(request)).isEqualTo(receipt);assertThat(revision()).isEqualTo(4);
        var redo=ranges.redoRange(command(4,first.id(),second.id()));assertThat(redo.completedCount()).isEqualTo(2);assertThat(revision()).isEqualTo(6);assertThat(current()).isEqualTo(after);assertThat(integrity.verifyCurrent().healthy()).isTrue();
    }
    @Test void gapsWrongOrderBaselineDuplicatesAndOversizedSelectionsCannotClaimAReceipt() {
        var baseline=latest();teams.create(context,"First","#123456");var one=latest();teams.create(context,"Second","#abcdef");var two=latest();teams.create(context,"Third","#123456");var three=latest();
        for(var targets:List.of(List.of(one.id()),List.of(three.id(),one.id()),List.of(two.id(),three.id()),List.of(three.id(),two.id(),one.id(),baseline.id())))
            assertThatThrownBy(()->ranges.undoRange(new HistoryRangeCommand(owner,3,targets,UUID.randomUUID()))).isInstanceOf(HistoryControlConflictException.class);
        assertThatThrownBy(()->command(3)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(()->command(3,three.id(),three.id())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(()->new HistoryRangeCommand(owner,3,java.util.stream.IntStream.range(0,101).mapToObj(i->UUID.randomUUID()).toList(),UUID.randomUUID())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(()->ranges.undoRange(command(2,three.id()))).isInstanceOf(HistoryControlConflictException.class);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM organisation_history_range_receipt",Long.class)).isZero();assertThat(revision()).isEqualTo(3);
    }
    @Test void failingSecondItemRetainsFirstCommitAndNeverAttemptsTheThird() {
        teams.create(context,"Oldest","#123456");var oldest=latest();teams.create(context,"Blocked","#123456");var blocked=latest();teams.create(context,"Newest","#123456");var newest=latest();
        var request=command(3,newest.id(),blocked.id(),oldest.id());
        var blockedTeam=current().teams().stream().filter(t->t.name().equals("Blocked")).findFirst().orElseThrow().id();
        jdbc.execute("CREATE FUNCTION reject_range_middle() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN IF OLD.id='"+blockedTeam+"'::uuid THEN RAISE EXCEPTION 'private personal failure'; END IF; RETURN OLD; END; $$");
        jdbc.execute("CREATE TRIGGER reject_range_middle BEFORE DELETE ON team FOR EACH ROW EXECUTE FUNCTION reject_range_middle()");
        HistoryRangeReceipt receipt;
        try {receipt=ranges.undoRange(request);} finally {jdbc.execute("DROP TRIGGER reject_range_middle ON team");jdbc.execute("DROP FUNCTION reject_range_middle()");}
        assertThat(receipt.status()).isEqualTo(HistoryRangeReceipt.Status.FAILED);assertThat(receipt.completedCount()).isEqualTo(1);assertThat(receipt.failedCount()).isEqualTo(1);assertThat(receipt.unstartedCount()).isEqualTo(1);
        assertThat(receipt.items()).extracting(HistoryRangeReceipt.Item::status).containsExactly(HistoryRangeReceipt.ItemStatus.COMPLETED,HistoryRangeReceipt.ItemStatus.FAILED,HistoryRangeReceipt.ItemStatus.UNSTARTED);
        assertThat(receipt.items().get(1).failureMessage()).doesNotContain("private","Blocked","PSQL");assertThat(revision()).isEqualTo(4);assertThat(current().teams()).extracting(OrganisationHistoryState.Team::name).containsExactlyInAnyOrder("Oldest","Blocked");
        assertThat(ranges.undoRange(request)).isEqualTo(receipt);assertThat(revision()).isEqualTo(4);assertThat(integrity.verifyCurrent().healthy()).isTrue();
    }
    @Test void idempotencyFingerprintBindsOperationExpectedRevisionAndOrderedTargets() {
        teams.create(context,"First","#123456");var first=latest();teams.create(context,"Second","#123456");var second=latest();var request=command(2,second.id(),first.id());var result=ranges.undoRange(request);
        assertThatThrownBy(()->ranges.redoRange(request)).isInstanceOf(HistoryControlConflictException.class);
        assertThatThrownBy(()->ranges.undoRange(new HistoryRangeCommand(owner,4,request.targetChangeSetIds(),request.idempotencyKey()))).isInstanceOf(HistoryControlConflictException.class);
        assertThatThrownBy(()->ranges.undoRange(new HistoryRangeCommand(owner,2,List.of(first.id(),second.id()),request.idempotencyKey()))).isInstanceOf(HistoryControlConflictException.class);
        assertThat(ranges.receipt(owner,result.receiptId())).isEqualTo(result);assertThatThrownBy(()->ranges.receipt(UUID.randomUUID(),result.receiptId())).isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
    }

    @Test void losingAdministratorAccessBetweenItemsPersistsATerminalFailure() {
        teams.create(context,"First","#123456");var first=latest();teams.create(context,"Second","#123456");var second=latest();
        var request=command(2,second.id(),first.id());
        var interruptingExecutor=new OrganisationHistoryRangeItemExecutor(null,null,null,null,null) {
            @Override public HistoryControlResult execute(UUID receiptId,int index,long revision) {
                var result=items.execute(receiptId,index,revision);
                jdbc.update("DELETE FROM app_user_role WHERE user_id=? AND role='ADMIN'",owner);
                return result;
            }
        };
        assertThatThrownBy(()->new OrganisationHistoryRangeService(receipts,interruptingExecutor).undoRange(request))
                .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
        var receipt=store.findRangeReceipt(owner,request.idempotencyKey()).orElseThrow();
        assertThat(store.findRangeItems(owner,receipt.id())).extracting(StoredHistoryRangeItem::status)
                .containsExactly(HistoryRangeItemStatus.COMPLETED,HistoryRangeItemStatus.FAILED);
        assertThat(store.findRangeItems(owner,receipt.id()).get(1).failureCode()).isEqualTo("AUTHORIZATION_CHANGED");
        assertThat(revision()).isEqualTo(3);
    }

    @Test void itemAndImmutableLinkRollBackTogetherAndCanResumeAfterProcessLoss() {
        teams.create(context,"First","#123456");var request=command(1,latest().id());
        var receipt=receipts.claim(request,OrganisationChangeKind.UNDO);
        jdbc.execute("ALTER TABLE organisation_change_set ADD CONSTRAINT reject_range_control CHECK(range_receipt_item_id IS NULL)");
        try {assertThatThrownBy(()->items.execute(receipt,0,1)).isInstanceOf(RuntimeException.class);}
        finally {jdbc.execute("ALTER TABLE organisation_change_set DROP CONSTRAINT reject_range_control");}
        assertThat(revision()).isEqualTo(1);assertThat(current().teams()).hasSize(1);
        assertThat(store.findRangeControl(store.findRangeItems(owner,receipt).getFirst().id())).isEmpty();
        assertThat(ranges.undoRange(request).completedCount()).isEqualTo(1);assertThat(revision()).isEqualTo(2);
    }

    @Test void failedReceiptProjectionCannotMisreportOrRepeatACommittedControl() {
        teams.create(context,"First","#123456");var request=command(1,latest().id());
        var receipt=receipts.claim(request,OrganisationChangeKind.UNDO);var committed=items.execute(receipt,0,1);
        jdbc.execute("ALTER TABLE organisation_history_range_receipt_item ADD CONSTRAINT reject_projection CHECK(status='UNSTARTED')");
        try {
            assertThatThrownBy(()->receipts.complete(owner,receipt,0)).isInstanceOf(RuntimeException.class);
            var result=ranges.receipt(owner,receipt);assertThat(result.completedCount()).isEqualTo(1);
            assertThat(result.items().getFirst().controlChangeSetId()).isEqualTo(committed.changeSetId());
        } finally {jdbc.execute("ALTER TABLE organisation_history_range_receipt_item DROP CONSTRAINT reject_projection");}
        assertThat(ranges.undoRange(request).completedCount()).isEqualTo(1);assertThat(revision()).isEqualTo(2);
    }

    @Test void eachItemUsesADistinctTransactionAndSurvivesCallerRollback() {
        teams.create(context,"First","#123456");var first=latest();teams.create(context,"Second","#123456");var second=latest();
        jdbc.execute("CREATE TABLE range_transaction_probe(txid bigint)");
        jdbc.execute("CREATE FUNCTION probe_range_transaction() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN INSERT INTO range_transaction_probe VALUES(txid_current()); RETURN OLD; END; $$");
        jdbc.execute("CREATE TRIGGER probe_range_transaction BEFORE DELETE ON team FOR EACH ROW EXECUTE FUNCTION probe_range_transaction()");
        try {
            assertThatThrownBy(()->new org.springframework.transaction.support.TransactionTemplate(transactions).executeWithoutResult(status->{
                assertThat(ranges.undoRange(command(2,second.id(),first.id())).completedCount()).isEqualTo(2);
                throw new IllegalStateException("caller rollback");
            })).hasMessage("caller rollback");
            assertThat(revision()).isEqualTo(4);assertThat(current().teams()).isEmpty();
            assertThat(jdbc.queryForObject("SELECT count(DISTINCT txid) FROM range_transaction_probe",Integer.class)).isEqualTo(2);
        } finally {
            jdbc.execute("DROP TRIGGER probe_range_transaction ON team");jdbc.execute("DROP FUNCTION probe_range_transaction()");jdbc.execute("DROP TABLE range_transaction_probe");
        }
    }
}
