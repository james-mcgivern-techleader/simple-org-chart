package com.jm.simpleorgchart.history;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.util.*;
import jakarta.persistence.EntityManager;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import com.jm.simpleorgchart.id.UuidV7Generator;
import com.jm.simpleorgchart.setup.OrganisationWriteGuard;
import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.user.UserRepository;
import com.jm.simpleorgchart.user.UserRole;

/** Receipt transactions always acquire the existing organisation lock before mutable result rows. */
@Service
public class OrganisationHistoryRangeTransactions {
    private final OrganisationHistoryStore store;
    private final OrganisationWriteGuard guard;
    private final OrganisationHistoryControlService controls;
    private final OrganisationHistoryReadService reads;
    private final UserRepository users;
    private final EntityManager entities;
    private final Clock clock;

    public OrganisationHistoryRangeTransactions(OrganisationHistoryStore store, OrganisationWriteGuard guard,
            OrganisationHistoryControlService controls, OrganisationHistoryReadService reads, UserRepository users,
            EntityManager entities, Clock clock) {
        this.store=store; this.guard=guard; this.controls=controls; this.reads=reads; this.users=users; this.entities=entities; this.clock=clock;
    }

    @Transactional(propagation=Propagation.REQUIRES_NEW)
    public UUID claim(HistoryRangeCommand command, OrganisationChangeKind operation) {
        if (operation!=OrganisationChangeKind.UNDO && operation!=OrganisationChangeKind.REDO) throw new IllegalArgumentException("Invalid range operation");
        var write=guard.lock(); entities.flush(); entities.clear(); requireAdministrator(command.actorId());
        String fingerprint=fingerprint(command,operation);
        var existing=store.findRangeReceipt(command.actorId(),command.idempotencyKey());
        if (existing.isPresent()) {
            if (!existing.get().requestFingerprint().equals(fingerprint)) throw new HistoryControlConflictException();
            projectItems(existing.get(),true);
            return existing.get().id();
        }
        if (write.currentRevision()!=command.expectedRevision()) throw new HistoryControlConflictException();
        var cursor=controls.cursor(write.currentRevision());
        var eligible=operation==OrganisationChangeKind.UNDO?cursor.undoActions():cursor.redoActions();
        var targets=command.targetChangeSetIds();
        if (targets.size()>eligible.size() || !eligible.subList(0,targets.size()).equals(targets)) throw new HistoryControlConflictException();
        var receipt=new StoredHistoryRangeReceipt(UuidV7Generator.generate(),command.actorId(),command.idempotencyKey(),operation,fingerprint,command.expectedRevision(),clock.instant());
        store.appendRangeReceipt(receipt,targets);
        return receipt.id();
    }

    @Transactional(propagation=Propagation.REQUIRES_NEW,readOnly=true,isolation=Isolation.REPEATABLE_READ)
    public HistoryRangeReceipt read(UUID actorId, UUID receiptId) {
        requireAdministrator(actorId);
        var receipt=store.findRangeReceiptById(actorId,receiptId).orElseThrow(HistoryNotFoundException::new);
        var items=projectItems(receipt,false);
        int completed=(int)items.stream().filter(i->i.status()==HistoryRangeItemStatus.COMPLETED).count();
        int failed=(int)items.stream().filter(i->i.status()==HistoryRangeItemStatus.FAILED||i.status()==HistoryRangeItemStatus.STALE).count();
        var status=items.stream().anyMatch(i->i.status()==HistoryRangeItemStatus.STALE)?HistoryRangeReceipt.Status.STALE:
                failed>0?HistoryRangeReceipt.Status.FAILED:completed==items.size()?HistoryRangeReceipt.Status.COMPLETED:HistoryRangeReceipt.Status.IN_PROGRESS;
        var response=items.stream().map(i->new HistoryRangeReceipt.Item(i.itemIndex(),i.targetChangeSetId(),HistoryRangeReceipt.ItemStatus.valueOf(i.status().name()),
                i.controlChangeSetId(),i.resultingRevision(),i.failureCode(),failureMessage(i.failureCode()))).toList();
        return new HistoryRangeReceipt(receipt.id(),receipt.operation(),receipt.expectedRevision(),receipt.createdAt(),status,completed,failed,items.size()-completed-failed,response,reads.head());
    }

    /** Internal orchestration only; authorization is revalidated inside the item transaction. */
    @Transactional(propagation=Propagation.REQUIRES_NEW,readOnly=true,isolation=Isolation.REPEATABLE_READ)
    public int nextPendingIndex(UUID actorId, UUID receiptId) {
        var receipt=store.findRangeReceiptById(actorId,receiptId).orElseThrow(HistoryNotFoundException::new);
        var items=projectItems(receipt,false);
        if(terminal(items)) return -1;
        return items.stream().filter(item->item.status()==HistoryRangeItemStatus.UNSTARTED)
                .mapToInt(StoredHistoryRangeItem::itemIndex).findFirst().orElse(-1);
    }

    @Transactional(propagation=Propagation.REQUIRES_NEW)
    public void complete(UUID actorId, UUID receiptId, int itemIndex) {
        guard.lock();
        var receipt=store.findRangeReceiptById(actorId,receiptId).orElseThrow(HistoryNotFoundException::new);
        var items=projectItems(receipt,true);
        if (itemIndex<0 || itemIndex>=items.size() || items.get(itemIndex).status()!=HistoryRangeItemStatus.COMPLETED)
            throw new IllegalStateException("Committed range control is missing");
    }

    @Transactional(propagation=Propagation.REQUIRES_NEW)
    public void fail(UUID actorId, UUID receiptId, int itemIndex, RuntimeException failure) {
        var write=guard.lock();
        var receipt=store.findRangeReceiptById(actorId,receiptId).orElseThrow(HistoryNotFoundException::new);
        var items=projectItems(receipt,true);
        if (itemIndex<0 || itemIndex>=items.size()) throw new IllegalArgumentException("Invalid range index");
        if (items.get(itemIndex).status()!=HistoryRangeItemStatus.UNSTARTED || terminal(items)) return;
        if (items.subList(0,itemIndex).stream().anyMatch(i->i.status()!=HistoryRangeItemStatus.COMPLETED)) throw new IllegalStateException("Range progress is inconsistent");
        boolean stale=write.currentRevision()!=Math.addExact(receipt.expectedRevision(),itemIndex);
        String code=stale?"HISTORY_CHANGED":failure instanceof AccessDeniedException?"AUTHORIZATION_CHANGED":
                failure instanceof HistoryControlConflictException?"UNSAFE_CHANGE":"HISTORY_UNAVAILABLE";
        store.failRangeItem(actorId,receiptId,itemIndex,stale?HistoryRangeItemStatus.STALE:HistoryRangeItemStatus.FAILED,code);
    }

    User requireAdministrator(UUID actorId) {
        var actor=users.findById(Objects.requireNonNull(actorId)).orElseThrow(()->new AccessDeniedException("Administrator required"));
        if (!actor.hasRole(UserRole.ADMIN)) throw new AccessDeniedException("Administrator required");
        return actor;
    }

    /** Requires a consistent read snapshot or the organisation write lock. Never executes a control. */
    List<StoredHistoryRangeItem> projectItems(StoredHistoryRangeReceipt receipt, boolean persist) {
        var stored=store.findRangeItems(receipt.actorId(),receipt.id());
        if(stored.isEmpty()||stored.size()>OrganisationHistoryStore.MAX_RANGE_SIZE) throw new IllegalStateException("Range items are unavailable");
        var result=new ArrayList<StoredHistoryRangeItem>();boolean stopped=false;
        for(int index=0;index<stored.size();index++) {
            var item=stored.get(index);if(item.itemIndex()!=index) throw new IllegalStateException("Range item sequence is inconsistent");
            var link=store.findRangeControl(item.id());
            if(link.isPresent()) {
                var control=link.get();long expected=Math.addExact(receipt.expectedRevision(),index+1L);
                UUID target=receipt.operation()==OrganisationChangeKind.UNDO?control.undoesChangeSetId():control.redoesChangeSetId();
                if(stopped||control.revision()!=expected||control.kind()!=receipt.operation()||!control.actorId().equals(receipt.actorId())
                        ||!Objects.equals(control.receiptId(),receipt.id())||!Objects.equals(target,item.targetChangeSetId())
                        ||item.status()==HistoryRangeItemStatus.FAILED||item.status()==HistoryRangeItemStatus.STALE)
                    throw new IllegalStateException("Range control link is inconsistent");
                if(item.status()==HistoryRangeItemStatus.COMPLETED && (!Objects.equals(item.controlChangeSetId(),control.id())||!Objects.equals(item.resultingRevision(),control.revision())))
                    throw new IllegalStateException("Range result disagrees with its control");
                if(item.status()==HistoryRangeItemStatus.UNSTARTED && persist) store.completeRangeItem(receipt.actorId(),receipt.id(),index,control.id(),control.revision());
                item=new StoredHistoryRangeItem(item.receiptId(),index,item.targetChangeSetId(),HistoryRangeItemStatus.COMPLETED,control.id(),control.revision(),null,item.id());
            } else if(item.status()==HistoryRangeItemStatus.COMPLETED) throw new IllegalStateException("Range control link is missing");
            if(item.status()!=HistoryRangeItemStatus.COMPLETED) stopped=true;
            result.add(item);
        }
        return List.copyOf(result);
    }

    static boolean terminal(List<StoredHistoryRangeItem> items) {
        return items.stream().anyMatch(i->i.status()==HistoryRangeItemStatus.FAILED||i.status()==HistoryRangeItemStatus.STALE);
    }
    private static String failureMessage(String code) {
        if(code==null)return null;
        return switch(code) {
            case "HISTORY_CHANGED" -> "The organisation changed. Refresh history before selecting another range.";
            case "AUTHORIZATION_CHANGED" -> "Administrator access changed. This range has stopped.";
            case "UNSAFE_CHANGE" -> "This change cannot safely be applied. Later items were not attempted.";
            default -> "History is unavailable. This range has stopped; contact an administrator.";
        };
    }
    private static String fingerprint(HistoryRangeCommand command,OrganisationChangeKind operation) {
        try {
            var digest=MessageDigest.getInstance("SHA-256");digest.update("history-range-v1:".getBytes(StandardCharsets.UTF_8));digest.update(operation.name().getBytes(StandardCharsets.UTF_8));
            var bytes=ByteBuffer.allocate(16+16+8+4+16*command.targetChangeSetIds().size());
            uuid(bytes,command.actorId());uuid(bytes,command.idempotencyKey());bytes.putLong(command.expectedRevision()).putInt(command.targetChangeSetIds().size());
            for(UUID target:command.targetChangeSetIds())uuid(bytes,target);
            return HexFormat.of().formatHex(digest.digest(bytes.array()));
        } catch(NoSuchAlgorithmException exception) {throw new IllegalStateException("SHA-256 is unavailable",exception);}
    }
    private static void uuid(ByteBuffer bytes,UUID id){bytes.putLong(id.getMostSignificantBits()).putLong(id.getLeastSignificantBits());}
}
