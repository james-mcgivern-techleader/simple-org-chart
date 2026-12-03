package com.jm.simpleorgchart.history;

import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.support.TransactionSynchronizationManager;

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

    /** Capture before import mutation; persist only if the validated result changes organisation state. */
    @Transactional(propagation=Propagation.MANDATORY)
    public PreparedImportCheckpoint prepareImport() {
        var state=reader.readCurrent();var snapshot=store.loadCursorSnapshot().orElseThrow();
        if(snapshot.cursor()==null||snapshot.organisationRevision()!=snapshot.cursor().revision())throw new IllegalStateException("History cursor is unavailable");
        Object key=new Object(),token=new Object();TransactionSynchronizationManager.bindSynchronizedResource(key,token);
        return new PreparedImportCheckpoint(state,snapshot.organisationRevision(),key,token);
    }
    public final class PreparedImportCheckpoint {
        private final OrganisationHistoryState state;private final long revision;private final Object key,token;
        private PreparedImportCheckpoint(OrganisationHistoryState state,long revision,Object key,Object token){this.state=state;this.revision=revision;this.key=key;this.token=token;}
        public OrganisationHistoryState state(){return state;}
        void persist(){
            if(TransactionSynchronizationManager.getResource(key)!=token)throw new IllegalStateException("Import checkpoint belongs to another transaction");
            var cursor=store.loadCursorSnapshot().orElseThrow();
            if(cursor.organisationRevision()!=revision||cursor.cursor()==null||cursor.cursor().revision()!=revision)throw new IllegalStateException("Import checkpoint revision changed");
            appendVerified(revision,CheckpointReason.PRE_IMPORT,state);
        }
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
        appendVerified(revision,reason,state);
    }
    private void appendVerified(long revision,CheckpointReason reason,OrganisationHistoryState state){
        long started=System.nanoTime();
        OrganisationHistoryDiagnostics.onCompletion("checkpoint",revision,1,started,java.util.UUID.randomUUID());
        for(var person:state.people())if(person.photo()!=null)blobs.require(person.photo().sha256());
        var existing=store.findCheckpoint(revision,reason);
        if(existing.isPresent()) {
            if(existing.get().schemaVersion()!=1 || !codec.decode(existing.get(),store).equals(state))
                throw new IllegalStateException("Existing checkpoint conflicts with current state");
            return;
        }
        store.appendCheckpoint(revision,reason,state);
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
