package com.jm.simpleorgchart.history;

import java.nio.charset.StandardCharsets;
import java.util.*;
import jakarta.persistence.EntityManager;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.jm.simpleorgchart.id.UuidV7Generator;
import com.jm.simpleorgchart.setup.OrganisationWriteGuard;
import com.jm.simpleorgchart.user.UserRepository;
import com.jm.simpleorgchart.user.UserRole;

@Service
public class OrganisationHistoryControlService {
    private final OrganisationWriteGuard guard;
    private final OrganisationHistoryStore store;
    private final OrganisationHistoryStateReader reader;
    private final OrganisationHistoryReplayService replay;
    private final OrganisationHistoryLiveApplier applier;
    private final UserRepository users;
    private final EntityManager entities;
    private final int maxChanges,maxEvents;
    private final long maxBytes;
    private final OrganisationHistoryEventCodec codec=new OrganisationHistoryEventCodec();
    public OrganisationHistoryControlService(OrganisationWriteGuard guard,OrganisationHistoryStore store,OrganisationHistoryStateReader reader,
            OrganisationHistoryReplayService replay,OrganisationHistoryLiveApplier applier,UserRepository users,EntityManager entities,
            @Value("${organisation.history.control.max-change-sets:100000}") int maxChanges,
            @Value("${organisation.history.control.max-events:100000}") int maxEvents,
            @Value("${organisation.history.control.max-bytes:67108864}") long maxBytes){
        this.guard=guard;this.store=store;this.reader=reader;this.replay=replay;this.applier=applier;this.users=users;this.entities=entities;
        this.maxChanges=maxChanges;this.maxEvents=maxEvents;this.maxBytes=maxBytes;
        if(maxChanges<1||maxEvents<1||maxBytes<1)throw new IllegalArgumentException("Control limits must be positive");
    }
    @Transactional public HistoryControlResult undoOne(HistoryControlCommand command){return diagnosedControl(command,false);}
    @Transactional public HistoryControlResult redoOne(HistoryControlCommand command){return diagnosedControl(command,true);}
    private HistoryControlResult diagnosedControl(HistoryControlCommand command,boolean redo) {
        long started=System.nanoTime();
        try {return control(command,redo);}
        catch(RuntimeException failure) {
            OrganisationHistoryDiagnostics.log(redo?"redo":"undo","BLOCKED",command==null?-1:command.expectedRevision(),0,started);
            throw failure;
        }
    }
    private HistoryControlResult control(HistoryControlCommand command,boolean redo){
        Objects.requireNonNull(command);var source=redo?OrganisationChangeSource.REDO:OrganisationChangeSource.UNDO;
        if(command.context().source()!=source)throw new IllegalArgumentException("Control source does not match operation");
        // The setup lock serializes both authorization revalidation and all following state checks.
        var initial=guard.lock();entities.flush();entities.clear();
        var actor=users.findById(command.context().actor().id()).orElseThrow(()->new AccessDeniedException("Administrator required"));
        if(!actor.hasRole(UserRole.ADMIN))throw new AccessDeniedException("Administrator required");
        if(initial.currentRevision()!=command.expectedRevision())throw new HistoryControlConflictException();
        validateRangeItem(command,redo);
        var target=store.findChangeSet(command.targetChangeSetId()).orElseThrow(HistoryNotFoundException::new);
        var cursor=cursor(command.expectedRevision());
        if(target.kind()!=OrganisationChangeKind.ORDINARY||!(redo?Objects.equals(cursor.nextRedoChangeSetId(),target.id()):Objects.equals(cursor.activeChangeSetId(),target.id())))throw new HistoryControlConflictException();
        var before=reader.readCurrent();
        if(!replay.replay(command.expectedRevision(),true).state().equals(before))throw new HistoryControlConflictException();
        var original=events(target);var concrete=redo?original:original.reversed().stream().map(OrganisationHistoryEvent::inverse).toList();
        var context=new OrganisationChangeContext(new OrganisationChangeActor(actor.getId(),actor.getFullName()),source,command.context().commandId(),null,command.context().receiptId(),target.id());
        var write=guard.lock(context);
        try {var after=applier.apply(before,concrete,actor.getId());if(after.equals(before))throw new HistoryControlConflictException();}
        catch(DataIntegrityViolationException|OptimisticLockingFailureException exception){throw new HistoryControlConflictException();}
        UUID id=UuidV7Generator.generate();var kind=redo?OrganisationChangeKind.REDO:OrganisationChangeKind.UNDO;
        UUID nextRedo=redo?(cursor.redoActions().size()>1?cursor.redoActions().get(1):null):target.id();
        var transition=new ValidatedHistoryControl(command.expectedRevision(),context,kind,id,target.parentChangeSetId(),redo?target.id():target.parentChangeSetId(),nextRedo,concrete,write.recording(),command.rangeReceiptItemId());
        write.recordControl(transition);
        return new HistoryControlResult(write.currentRevision(),id,target.id(),kind);
    }
    HistoryCursor cursor(long revision){
        var changes=new ArrayList<StoredOrganisationChangeSet>();long last=-1;
        while(last<revision){var page=store.pageAfterRevision(last,revision);if(page.isEmpty()||page.size()>maxChanges-changes.size())throw new IllegalStateException("History control scan is unavailable");changes.addAll(page);last=page.getLast().revision();}
        var result=HistoryCursor.project(changes);var stored=store.loadCursor().orElseThrow();
        if(stored.revision()!=revision||!Objects.equals(stored.activeChangeSetId(),result.activeChangeSetId())||!Objects.equals(stored.nextRedoChangeSetId(),result.nextRedoChangeSetId()))throw new IllegalStateException("History control cursor is inconsistent");
        return result;
    }
    private void validateRangeItem(HistoryControlCommand command,boolean redo) {
        if(command.rangeReceiptItemId()==null)return;
        if(command.context().receiptId()==null)throw new IllegalArgumentException("Range receipt is required");
        var receipt=store.findRangeReceiptById(command.context().actor().id(),command.context().receiptId()).orElseThrow(HistoryNotFoundException::new);
        var items=store.findRangeItems(receipt.actorId(),receipt.id());
        var item=items.stream().filter(i->i.id().equals(command.rangeReceiptItemId())).findFirst().orElseThrow(HistoryNotFoundException::new);
        if(receipt.operation()!=(redo?OrganisationChangeKind.REDO:OrganisationChangeKind.UNDO)
                ||!Objects.equals(command.context().commandId(),receipt.idempotencyKey())||!item.targetChangeSetId().equals(command.targetChangeSetId())
                ||command.expectedRevision()!=Math.addExact(receipt.expectedRevision(),item.itemIndex())||item.status()!=HistoryRangeItemStatus.UNSTARTED
                ||store.findRangeControl(item.id()).isPresent()
                ||items.stream().anyMatch(i->i.status()==HistoryRangeItemStatus.FAILED||i.status()==HistoryRangeItemStatus.STALE))throw new HistoryControlConflictException();
        for(var prior:items.subList(0,item.itemIndex())) {
            var link=store.findRangeControl(prior.id()).orElseThrow(HistoryControlConflictException::new);
            if(link.revision()!=Math.addExact(receipt.expectedRevision(),prior.itemIndex()+1L))throw new HistoryControlConflictException();
        }
    }
    private List<OrganisationHistoryEvent> events(StoredOrganisationChangeSet target){
        var result=new ArrayList<OrganisationHistoryEvent>();long bytes=0;int next=0;
        while(true){var page=store.pageEvents(target.id(),next-1);if(page.isEmpty())break;
            for(var row:page){bytes+=row.event().payload().getBytes(StandardCharsets.UTF_8).length;
                if(row.sequence()!=next++||next>maxEvents||bytes>maxBytes)throw new IllegalStateException("History control event sequence is unavailable");
                try{result.add(codec.decode(row.event()));}catch(IllegalArgumentException ex){throw new IllegalStateException("History control event is unavailable",ex);}
            }
        }
        if(result.isEmpty())throw new IllegalStateException("History control event sequence is unavailable");return List.copyOf(result);
    }
}
