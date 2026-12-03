package com.jm.simpleorgchart.history;

import java.util.UUID;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import com.jm.simpleorgchart.setup.OrganisationWriteGuard;

/** One committed organisation control per invocation; receipt projection completion is recoverable. */
@Service
public class OrganisationHistoryRangeItemExecutor {
    private final OrganisationHistoryStore store;
    private final OrganisationHistoryControlService controls;
    private final OrganisationHistoryRangeTransactions receipts;
    private final OrganisationWriteGuard guard;
    private final EntityManager entities;
    public OrganisationHistoryRangeItemExecutor(OrganisationHistoryStore store,OrganisationHistoryControlService controls,
            OrganisationHistoryRangeTransactions receipts,OrganisationWriteGuard guard,EntityManager entities) {
        this.store=store;this.controls=controls;this.receipts=receipts;this.guard=guard;this.entities=entities;
    }
    @Transactional(propagation=Propagation.REQUIRES_NEW)
    public HistoryControlResult execute(UUID receiptId,int itemIndex,long expectedRevision) {
        var write=guard.lock();entities.flush();entities.clear();
        var receipt=store.findRangeReceiptInternal(receiptId).orElseThrow(HistoryNotFoundException::new);
        var actor=receipts.requireAdministrator(receipt.actorId());var items=receipts.projectItems(receipt,true);
        if(itemIndex<0||itemIndex>=items.size()||expectedRevision!=Math.addExact(receipt.expectedRevision(),itemIndex))throw new IllegalArgumentException("Invalid range execution item");
        var item=items.get(itemIndex);
        if(item.status()==HistoryRangeItemStatus.COMPLETED)return new HistoryControlResult(item.resultingRevision(),item.controlChangeSetId(),item.targetChangeSetId(),receipt.operation());
        if(OrganisationHistoryRangeTransactions.terminal(items)||items.subList(0,itemIndex).stream().anyMatch(i->i.status()!=HistoryRangeItemStatus.COMPLETED)||write.currentRevision()!=expectedRevision)throw new HistoryControlConflictException();
        var source=receipt.operation()==OrganisationChangeKind.UNDO?OrganisationChangeSource.UNDO:OrganisationChangeSource.REDO;
        var context=new OrganisationChangeContext(new OrganisationChangeActor(actor.getId(),actor.getFullName()),source,receipt.idempotencyKey(),null,receipt.id(),item.targetChangeSetId());
        var command=new HistoryControlCommand(expectedRevision,item.targetChangeSetId(),context,item.id());
        return receipt.operation()==OrganisationChangeKind.UNDO?controls.undoOne(command):controls.redoOne(command);
    }
}
