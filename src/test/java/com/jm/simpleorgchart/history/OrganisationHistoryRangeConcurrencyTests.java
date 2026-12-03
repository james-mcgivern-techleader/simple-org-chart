package com.jm.simpleorgchart.history;

import static org.assertj.core.api.Assertions.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class OrganisationHistoryRangeConcurrencyTests extends HistoryReplayTestSupport {
    @Autowired OrganisationHistoryRangeService ranges;
    @Autowired OrganisationHistoryRangeTransactions receipts;
    @Autowired OrganisationHistoryRangeItemExecutor executor;
    @Test void simultaneousSameKeyRequestsShareOneReceiptAndOneControlPerItem() throws Exception {
        teams.create(context,"First","#123456");var first=latest();teams.create(context,"Second","#123456");var second=latest();var command=new HistoryRangeCommand(owner,2,List.of(second.id(),first.id()),UUID.randomUUID());var start=new CountDownLatch(1);
        try(var pool=Executors.newFixedThreadPool(2)){
            Callable<HistoryRangeReceipt> task=()->{start.await();return ranges.undoRange(command);};var one=pool.submit(task);var two=pool.submit(task);start.countDown();
            var a=one.get(30,TimeUnit.SECONDS);var b=two.get(30,TimeUnit.SECONDS);assertThat(a.receiptId()).isEqualTo(b.receiptId());assertThat(a.completedCount()).isEqualTo(2);assertThat(b.completedCount()).isEqualTo(2);
        }
        assertThat(revision()).isEqualTo(4);assertThat(jdbc.queryForObject("SELECT count(*) FROM organisation_history_range_receipt",Long.class)).isEqualTo(1);assertThat(jdbc.queryForObject("SELECT count(*) FROM organisation_change_set WHERE kind='UNDO'",Long.class)).isEqualTo(2);
    }
    @Test void ordinaryCommitBetweenItemsStopsTheResumedRangeAtTheUnexpectedHead() {
        teams.create(context,"First","#123456");var first=latest();teams.create(context,"Second","#123456");var second=latest();var command=new HistoryRangeCommand(owner,2,List.of(second.id(),first.id()),UUID.randomUUID());
        var receipt=receipts.claim(command,OrganisationChangeKind.UNDO);executor.execute(receipt,0,2);teams.create(context,"Intervening","#abcdef");
        var result=ranges.undoRange(command);assertThat(result.status()).isEqualTo(HistoryRangeReceipt.Status.STALE);assertThat(result.completedCount()).isEqualTo(1);assertThat(result.items().get(1).status()).isEqualTo(HistoryRangeReceipt.ItemStatus.STALE);assertThat(revision()).isEqualTo(4);assertThat(current().teams()).extracting(OrganisationHistoryState.Team::name).containsExactlyInAnyOrder("First","Intervening");
    }
    @Test void ordinaryCommitBetweenRedoItemsClearsTheBranchAndStopsIt() {
        teams.create(context,"First","#123456");var first=latest();teams.create(context,"Second","#123456");var second=latest();ranges.undoRange(new HistoryRangeCommand(owner,2,List.of(second.id(),first.id()),UUID.randomUUID()));
        var command=new HistoryRangeCommand(owner,4,List.of(first.id(),second.id()),UUID.randomUUID());var receipt=receipts.claim(command,OrganisationChangeKind.REDO);executor.execute(receipt,0,4);teams.create(context,"Intervening","#abcdef");
        var result=ranges.redoRange(command);assertThat(result.status()).isEqualTo(HistoryRangeReceipt.Status.STALE);assertThat(result.completedCount()).isEqualTo(1);assertThat(revision()).isEqualTo(6);assertThat(store.loadCursor().orElseThrow().nextRedoChangeSetId()).isNull();assertThat(integrity.verifyCurrent().healthy()).isTrue();
    }
}
