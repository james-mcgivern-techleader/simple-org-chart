package com.jm.simpleorgchart.history;

import java.time.Instant;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import com.jm.simpleorgchart.history.event.ProfilePhotoHistoryEvent;

@Service
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class OrganisationHistoryReplayService {
    private final OrganisationHistoryStore store;
    private final OrganisationHistoryStateCodec states;
    private final OrganisationHistoryBlobStore blobs;
    private final OrganisationHistoryEventCodec events = new OrganisationHistoryEventCodec();
    private final OrganisationHistoryReducer reducer = new OrganisationHistoryReducer();
    private final long maxChangeSets;
    private final long maxEvents;
    private final long maxBytes;
    private final long maxElapsedMs;
    private final long maxCheckpointFragments;

    @org.springframework.beans.factory.annotation.Autowired
    public OrganisationHistoryReplayService(OrganisationHistoryStore store, OrganisationHistoryStateCodec states, OrganisationHistoryBlobStore blobs,
            @Value("${organisation.history.replay.max-change-sets:100000}") long maxChangeSets,
            @Value("${organisation.history.replay.max-events:100000}") long maxEvents,
            @Value("${organisation.history.replay.max-bytes:67108864}") long maxBytes,
            @Value("${organisation.history.replay.max-elapsed-ms:10000}") long maxElapsedMs,
            @Value("${organisation.history.replay.max-checkpoint-fragments:100000}") long maxCheckpointFragments) {
        this.store=store;this.states=states;this.blobs=blobs;
        if(maxChangeSets<1 || maxEvents<1 || maxBytes<1 || maxElapsedMs<1 || maxCheckpointFragments<1)throw new IllegalArgumentException("Replay budgets must be positive");
        this.maxChangeSets=maxChangeSets;this.maxEvents=maxEvents;this.maxBytes=maxBytes;this.maxElapsedMs=maxElapsedMs;
        this.maxCheckpointFragments=maxCheckpointFragments;
    }

    public OrganisationHistoryReplayService(OrganisationHistoryStore store, OrganisationHistoryStateCodec states, OrganisationHistoryBlobStore blobs,
            long maxChangeSets,long maxEvents,long maxBytes,long maxElapsedMs) {
        this(store,states,blobs,maxChangeSets,maxEvents,maxBytes,maxElapsedMs,100000);
    }

    public OrganisationHistoryState stateAt(long revision) { return replay(revision,false).state(); }

    public ResolvedHistoryBoundary resolveAtOrBefore(Instant instant) {
        Objects.requireNonNull(instant);
        baseline(new ReadBudget(System.nanoTime()));
        var change=store.findAtOrBefore(instant).orElseThrow(()->new IllegalArgumentException("No history exists before the completed baseline"));
        return new ResolvedHistoryBoundary(change.revision(),change.id(),change.committedAt());
    }

    ReplayResult replay(long revision, boolean fromBaseline) {
        long started=System.nanoTime();long count=0;
        var budget=new ReadBudget(started);
        try {
            if(revision<0 || store.findChangeSetAtRevision(revision).isEmpty())throw new IllegalArgumentException("History revision is unavailable");
            var baseline=baseline(budget);
            var changes=orderedChanges(revision,started);
            var projected=projectCursor(changes);
            String layoutProblem=store.eventLayoutProblem(revision);
            if(layoutProblem!=null)throw blocked(layoutProblem);
            var state=baseline;
            long checkpointRevision=0;
            boolean fallback=false;
            if(!fromBaseline) {
                var checkpoint=store.loadCheckpointAtOrBefore(revision).orElseThrow(()->blocked("BASELINE_MISSING"));
                if(checkpoint.revision()>0 || checkpoint.reason()!=CheckpointReason.BASELINE) {
                    try {
                        if(checkpoint.schemaVersion()!=1)throw new IllegalArgumentException();
                        var decoded=states.decode(checkpoint,store,budget::fragment);
                        if(!decoded.setup().equals(baseline.setup()))throw new IllegalArgumentException();
                        state=decoded;checkpointRevision=checkpoint.revision();
                    } catch(IllegalArgumentException exception) {
                        fallback=true;
                        OrganisationHistoryDiagnostics.log("replay","CHECKPOINT_FALLBACK",checkpoint.revision(),0,started);
                    }
                }
                if (store.countOrdinaryChanges(checkpoint.revision(), revision) >= OrganisationHistoryCheckpointService.ORDINARY_INTERVAL) {
                    state = baseline;
                    checkpointRevision = 0;
                    fallback = true;
                    OrganisationHistoryDiagnostics.log("replay", "CHECKPOINT_FALLBACK", revision, 0, started);
                }
            }
            var verifiedBlobs=new HashMap<String,Integer>();
            requirePhotos(state,verifiedBlobs);
            for(var change:changes) {
                if(change.revision()<=checkpointRevision)continue;
                var batch=reducer.beginChangeSet(state);
                int sequence=-1;
                while(true) {
                    checkTime(started);
                    var page=store.pageEvents(change.id(),sequence);
                    if(page.isEmpty())break;
                    for(var stored:page) {
                        if(stored.sequence()!=sequence+1)throw blocked("EVENT_SEQUENCE");
                        sequence=stored.sequence();var encoded=stored.event();
                        budget.bytes(encoded.payload().getBytes(StandardCharsets.UTF_8).length);
                        if(count>=maxEvents)throw blocked("REPLAY_LIMIT");
                        checkTime(started);
                        OrganisationHistoryEvent event;
                        try {event=events.decode(encoded);}catch(IllegalArgumentException exception){throw blocked("EVENT_PAYLOAD");}
                        if(event instanceof ProfilePhotoHistoryEvent photo) {
                            requirePhoto(photo.previousPhoto(),verifiedBlobs);requirePhoto(photo.currentPhoto(),verifiedBlobs);
                        }
                        try {batch.apply(event);}catch(IllegalArgumentException exception){throw blocked("EVENT_STATE");}
                        count++;
                    }
                }
                try {state=batch.finish();}catch(IllegalArgumentException exception){throw blocked("EVENT_STATE");}
                requirePhotos(state,verifiedBlobs);
            }
            checkTime(started);
            OrganisationHistoryDiagnostics.log("replay",fallback?"CHECKPOINT_FALLBACK":"OK",revision,count,started);
            return new ReplayResult(state,projected,count,fallback);
        } catch(RuntimeException exception) {
            OrganisationHistoryDiagnostics.log("replay","BLOCKED",revision,count,started);
            throw exception;
        }
    }

    public StoredHistoryCursor rebuildCursor(long revision) { long started=System.nanoTime();baseline(new ReadBudget(started));return projectCursor(orderedChanges(revision,started)); }

    private OrganisationHistoryState baseline(ReadBudget budget) {
        var envelope=store.findChangeSetAtRevision(0).orElseThrow(()->blocked("BASELINE_MISSING"));
        if(envelope.kind()!=OrganisationChangeKind.BASELINE)throw blocked("BASELINE_INVALID");
        var checkpoint=store.findCheckpoint(0,CheckpointReason.BASELINE).orElseThrow(()->blocked("BASELINE_MISSING"));
        try {
            if(checkpoint.schemaVersion()!=1)throw new IllegalArgumentException();
            var state=states.decode(checkpoint,store,budget::fragment);
            if(!state.setup().ownerUserId().equals(envelope.actorId()))throw new IllegalArgumentException();
            return state;
        } catch(IllegalArgumentException exception){throw blocked("BASELINE_INVALID");}
    }

    /** Failed checkpoint attempts consume the same byte/time budget as successful reads and events. */
    private final class ReadBudget {
        private final long started;
        private long bytes, fragments;
        ReadBudget(long started) { this.started=started; }
        void fragment(long size) {
            if(size>0 && ++fragments>maxCheckpointFragments)throw new HistoryReplayLimitException();
            bytes(size);
        }
        void bytes(long size) {
            if(size>maxBytes-bytes || OrganisationHistoryDiagnostics.elapsed(started)>=maxElapsedMs)throw new HistoryReplayLimitException();
            bytes+=size;
        }
    }

    private List<StoredOrganisationChangeSet> orderedChanges(long revision,long started) {
        if(revision<0)throw new IllegalArgumentException("History revision must be nonnegative");
        var result=new ArrayList<StoredOrganisationChangeSet>();long last=-1;
        while(last<revision) {
            checkTime(started);
            var page=store.pageAfterRevision(last,revision);
            if(page.isEmpty())throw blocked("REVISION_SEQUENCE");
            for(var change:page) {
                if(result.size()>=maxChangeSets)throw blocked("REPLAY_LIMIT");
                if(change.revision()!=last+1)throw blocked("REVISION_SEQUENCE");
                result.add(change);last=change.revision();
            }
        }
        return List.copyOf(result);
    }

    private void checkTime(long started) {
        if(OrganisationHistoryDiagnostics.elapsed(started)>=maxElapsedMs)throw blocked("REPLAY_LIMIT");
    }

    private StoredHistoryCursor projectCursor(List<StoredOrganisationChangeSet> changes) {
        var known=new HashMap<UUID,StoredOrganisationChangeSet>();var redo=new ArrayDeque<UUID>();UUID active=null;long revision=0;
        for(var change:changes) {
            revision=change.revision();
            switch(change.kind()) {
                case BASELINE -> {if(revision!=0 || active!=null)throw blocked("CURSOR_RELATIONSHIP");active=change.id();}
                case ORDINARY -> {
                    if(!Objects.equals(active,change.parentChangeSetId()))throw blocked("CURSOR_RELATIONSHIP");
                    active=change.id();redo.clear();
                }
                case UNDO -> {
                    var target=known.get(change.undoesChangeSetId());
                    if(target==null || target.kind()!=OrganisationChangeKind.ORDINARY || !target.id().equals(active)
                            || !Objects.equals(change.parentChangeSetId(),target.parentChangeSetId()))throw blocked("CURSOR_RELATIONSHIP");
                    active=target.parentChangeSetId();redo.push(target.id());
                }
                case REDO -> {
                    var target=known.get(change.redoesChangeSetId());
                    if(target==null || redo.isEmpty() || !redo.peek().equals(target.id()) || !Objects.equals(active,target.parentChangeSetId())
                            || !Objects.equals(change.parentChangeSetId(),target.parentChangeSetId()))throw blocked("CURSOR_RELATIONSHIP");
                    active=redo.pop();
                }
            }
            known.put(change.id(),change);
        }
        if(active==null)throw blocked("BASELINE_MISSING");
        return new StoredHistoryCursor(revision,active,redo.peek());
    }

    private void requirePhotos(OrganisationHistoryState state, Map<String,Integer> verified) {
        for(var person:state.people())if(person.photo()!=null)requireBlob(person.photo().sha256(),verified);
    }
    private void requirePhoto(ProfilePhotoHistoryEvent.PhotoReference photo, Map<String,Integer> verified) {
        if(photo==null)return;
        if(requireBlob(photo.digest().sha256(),verified)!=photo.processedByteSize())throw blocked("BLOB_SIZE");
    }
    private int requireBlob(String digest, Map<String,Integer> verified) {
        if(verified.containsKey(digest))return verified.get(digest);
        try {int size=blobs.require(digest).length;verified.put(digest,size);return size;}
        catch(IllegalArgumentException | IllegalStateException exception){throw blocked("BLOB_UNAVAILABLE");}
    }
    static IllegalStateException blocked(String code) {return new IllegalStateException("History replay blocked: "+code);}
    record ReplayResult(OrganisationHistoryState state,StoredHistoryCursor cursor,long eventCount,boolean checkpointFallback) {}
}
