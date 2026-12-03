package com.jm.simpleorgchart.history;

import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OrganisationHistoryCheckpointService {
    public static final int ORDINARY_INTERVAL=100;
    private final OrganisationHistoryStore store;
    private final OrganisationHistoryStateReader reader;
    private final OrganisationHistoryStateCodec codec;
    private final OrganisationHistoryBlobStore blobs;

    public OrganisationHistoryCheckpointService(OrganisationHistoryStore store,OrganisationHistoryStateReader reader,
            OrganisationHistoryStateCodec codec,OrganisationHistoryBlobStore blobs) {
        this.store=store;this.reader=reader;this.codec=codec;this.blobs=blobs;
    }

    /** A checkpoint describes the locked, already-persisted ledger revision; imports call this before mutation. */
    @Transactional
    public void checkpoint(long revision,CheckpointReason reason,OrganisationHistoryState state) {
        Objects.requireNonNull(reason);Objects.requireNonNull(state);
        if(reason==CheckpointReason.BASELINE)throw new IllegalArgumentException("Only setup completion establishes the baseline");
        var current=reader.readCurrent(); // shared setup lock held until this transaction commits
        var cursor=store.loadCursorSnapshot().orElseThrow(()->new IllegalStateException("History cursor is unavailable"));
        if(cursor.cursor()==null || cursor.organisationRevision()!=revision || cursor.cursor().revision()!=revision || !current.equals(state))
            throw new IllegalArgumentException("Checkpoint must describe the current committed organisation revision");
        for(var person:state.people())if(person.photo()!=null)blobs.require(person.photo().sha256());
        var existing=store.findCheckpoint(revision,reason);
        if(existing.isPresent()) {
            if(existing.get().schemaVersion()!=1 || !codec.decode(existing.get().canonicalJson()).equals(state))
                throw new IllegalStateException("Existing checkpoint conflicts with current state");
            return;
        }
        store.appendCheckpoint(revision,reason,codec.encode(state));
    }

    @Transactional
    public void maybeCheckpointAfterOrdinary(long revision) {
        var change=store.findChangeSetAtRevision(revision).orElseThrow(()->new IllegalArgumentException("History revision is unavailable"));
        if(change.kind()!=OrganisationChangeKind.ORDINARY)return;
        var latest=store.loadCheckpointAtOrBefore(revision).orElseThrow(()->new IllegalStateException("History baseline checkpoint is unavailable"));
        if(store.countOrdinaryChanges(latest.revision(),revision)>=ORDINARY_INTERVAL)
            checkpoint(revision,CheckpointReason.PERIODIC,reader.readCurrent());
    }
}
