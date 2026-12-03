package com.jm.simpleorgchart.history;

import static org.assertj.core.api.Assertions.*;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.transaction.support.TransactionTemplate;
import com.jm.simpleorgchart.history.compare.OrganisationHistoryCompareService;

@ExtendWith(OutputCaptureExtension.class)
class OrganisationHistoryAuditTests extends HistoryReplayTestSupport {
    @Autowired OrganisationHistoryRangeService ranges;
    @Autowired OrganisationHistoryBlobStore blobs;
    @Autowired OrganisationHistoryCompareService compare;
    @Autowired OrganisationHistoryRangeTransactions receipts;
    @Autowired OrganisationHistoryRangeItemExecutor executor;
    @Autowired OrganisationHistoryControlService controls;

    @Test void blockedSingleControlsAreDiagnosedWithoutRawCommandIdentifiers(CapturedOutput output) {
        teams.create(context,"Private team sentinel","#123456");var action=latest();
        UUID privateKey=UUID.randomUUID();
        for(var source:List.of(OrganisationChangeSource.UNDO,OrganisationChangeSource.REDO)) {
            var controlContext=new OrganisationChangeContext(context.actor(),source,privateKey,null,null,action.id());
            var command=new HistoryControlCommand(0,action.id(),controlContext,null);
            assertThatThrownBy(()->{if(source==OrganisationChangeSource.UNDO)controls.undoOne(command);else controls.redoOne(command);})
                    .isInstanceOf(HistoryControlConflictException.class);
        }
        assertThat(historyLogs(output)).contains("operation=undo outcome=BLOCKED", "operation=redo outcome=BLOCKED").doesNotContain(privateKey.toString());
        assertSafe(historyLogs(output));
    }

    @Test void partialRangeRetainsCountAndCorrelationWithoutRawFailure(CapturedOutput output) {
        teams.create(context,"Private team sentinel","#123456");var one=latest();
        teams.create(context,"Second","#123456");var two=latest();
        teams.create(context,"Third","#123456");var three=latest();
        var request=new HistoryRangeCommand(owner,3,List.of(three.id(),two.id(),one.id()),UUID.randomUUID());
        var failing=new OrganisationHistoryRangeItemExecutor(null,null,null,null,null) {
            @Override public HistoryControlResult execute(UUID receiptId,int index,long revision) {
                if(index==1)throw new IllegalStateException("private raw failure sentinel");
                return executor.execute(receiptId,index,revision);
            }
        };
        var result=new OrganisationHistoryRangeService(receipts,failing).undoRange(request);
        assertThat(result.completedCount()).isEqualTo(1);assertThat(result.failedCount()).isEqualTo(1);assertThat(result.unstartedCount()).isEqualTo(1);
        assertThat(historyLogs(output)).contains("operation=range outcome=FAILED revision=4 eventCount=1", "correlation="+result.receiptId()).doesNotContain(request.idempotencyKey().toString());
        assertSafe(historyLogs(output));
        assertThat(output.getAll()).doesNotContain("private raw failure sentinel");
    }

    @Test void corruptBaselineBlocksReplayAndComparisonWithSafeOutcome(CapturedOutput output) {
        var instant=latest().committedAt();
        jdbc.update("UPDATE organisation_history_checkpoint SET payload='{}'::jsonb WHERE reason='BASELINE'");
        assertThatThrownBy(()->replay.stateAt(0)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(()->compare.compare(instant,instant)).isInstanceOf(RuntimeException.class);
        assertThat(historyLogs(output)).contains("operation=replay outcome=BLOCKED", "operation=compare outcome=BLOCKED");
        assertSafe(historyLogs(output));
    }

    @Test void committedWritesControlsSnapshotsAndReadsHaveBoundedDiagnostics(CapturedOutput output) {
        teams.create(context,"Private team sentinel","#123456");
        var action=latest();
        checkpoints.checkpoint(1,CheckpointReason.PRE_IMPORT,current());
        var request=new HistoryRangeCommand(owner,1,List.of(action.id()),UUID.randomUUID());
        var receipt=ranges.undoRange(request);
        ranges.redoRange(new HistoryRangeCommand(owner,2,List.of(action.id()),UUID.randomUUID()));
        location("Private profile sentinel");
        byte[] photo="Private photo bytes sentinel".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        String digest=OrganisationHistoryBlobStoreTests.digest(photo);
        photos.replace(context,owner,new com.jm.simpleorgchart.personprofile.ProcessedPhoto(photo,digest));
        compare.compare(store.findChangeSetAtRevision(0).orElseThrow().committedAt(),latest().committedAt());
        integrity.verifyCurrent();
        String logs=historyLogs(output);
        for(String operation:List.of("ordinary","checkpoint","undo","redo","range","replay","compare","verify"))
            assertThat(logs).contains("operation="+operation+" ");
        assertThat(logs).contains("outcome=COMMITTED", "correlation="+receipt.receiptId()).doesNotContain(request.idempotencyKey().toString());
        assertSafe(logs);
        assertThat(output.getAll()).doesNotContain("Private profile sentinel","Private photo bytes sentinel",digest,"Replay owner","replay@example.com");
    }

    @Test void rollbackIsNeverReportedAsCommitted(CapturedOutput output) {
        assertThatThrownBy(()->new TransactionTemplate(transactions).executeWithoutResult(status->{
            teams.create(context,"Private team sentinel","#123456");
            throw new IllegalStateException("private raw failure sentinel");
        })).isInstanceOf(IllegalStateException.class);
        assertThat(historyLogs(output)).contains("operation=ordinary outcome=ROLLED_BACK").doesNotContain("operation=ordinary outcome=COMMITTED");
        assertSafe(historyLogs(output));
    }

    @Test void missingBlobAndIntegrityFailureDoNotLeakPayloads(CapturedOutput output) {
        assertThatThrownBy(()->blobs.require("a".repeat(64))).isInstanceOf(IllegalStateException.class);
        teams.create(context,"Before","#123456");
        jdbc.update("UPDATE team SET name='Private team sentinel'");
        assertThat(integrity.verifyCurrent().healthy()).isFalse();
        assertThat(historyLogs(output)).contains("operation=blob outcome=UNAVAILABLE", "operation=verify");
        assertSafe(historyLogs(output));
    }

    private static String historyLogs(CapturedOutput output) {
        return output.getAll().lines().filter(line->line.contains("operation=")).collect(java.util.stream.Collectors.joining("\n"));
    }
    private static void assertSafe(String logs) {
        assertThat(logs).doesNotContain("Replay owner","replay@example.com","Private team sentinel","private raw failure sentinel","a".repeat(64),"payload=","photo=","Exception:");
        assertThat(logs.lines()).allSatisfy(line->assertThat(line).contains("outcome=","revision=","eventCount=","elapsedMs=","correlation="));
    }
}
