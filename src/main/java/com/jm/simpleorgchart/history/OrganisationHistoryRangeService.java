package com.jm.simpleorgchart.history;

import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Each item commits independently. No transaction spans the loop or its failure handling. */
@Service
@Transactional(propagation = Propagation.NOT_SUPPORTED)
public class OrganisationHistoryRangeService {
    private final OrganisationHistoryRangeTransactions receipts;
    private final OrganisationHistoryRangeItemExecutor executor;

    public OrganisationHistoryRangeService(OrganisationHistoryRangeTransactions receipts, OrganisationHistoryRangeItemExecutor executor) {
        this.receipts = receipts; this.executor = executor;
    }

    public HistoryRangeReceipt undoRange(HistoryRangeCommand command) { return run(command, OrganisationChangeKind.UNDO); }
    public HistoryRangeReceipt redoRange(HistoryRangeCommand command) { return run(command, OrganisationChangeKind.REDO); }
    public HistoryRangeReceipt receipt(UUID actorId, UUID receiptId) { return receipts.read(actorId, receiptId); }

    private HistoryRangeReceipt run(HistoryRangeCommand command, OrganisationChangeKind operation) {
        long started=System.nanoTime();
        try {
            var receipt=execute(command,operation);
            OrganisationHistoryDiagnostics.log("range",receipt.status().name(),receipt.head().revision(),receipt.completedCount(),started,receipt.receiptId());
            return receipt;
        } catch(RuntimeException failure) {
            OrganisationHistoryDiagnostics.log("range","BLOCKED",command.expectedRevision(),0,started,UUID.randomUUID());
            throw failure;
        }
    }
    private HistoryRangeReceipt execute(HistoryRangeCommand command, OrganisationChangeKind operation) {
        UUID receiptId = receipts.claim(command, operation);
        for (int attempt = 0; attempt < command.targetChangeSetIds().size(); attempt++) {
            int index = receipts.nextPendingIndex(command.actorId(), receiptId);
            if (index < 0) break;
            try {
                executor.execute(receiptId, index, Math.addExact(command.expectedRevision(), index));
                receipts.complete(command.actorId(), receiptId, index);
            } catch (RuntimeException failure) {
                receipts.fail(command.actorId(), receiptId, index, failure);
                return receipts.read(command.actorId(), receiptId);
            }
        }
        return receipts.read(command.actorId(), receiptId);
    }
}
