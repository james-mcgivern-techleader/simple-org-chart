package com.jm.simpleorgchart.history;

import static org.assertj.core.api.Assertions.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class OrganisationHistoryCheckpointFragmentTests extends HistoryReplayTestSupport {
    @org.springframework.beans.factory.annotation.Autowired OrganisationHistoryBlobStore blobs;

    @Test void checkpointFragmentCountHasAnIndependentConfigurableBudget() {
        teams.create(context,"One","#123456");checkpoints.checkpoint(1,CheckpointReason.PRE_IMPORT,current());
        var limited=new OrganisationHistoryReplayService(store,stateCodec,blobs,100,100,64*1024*1024,10_000,1);
        assertThatThrownBy(()->limited.stateAt(1)).isInstanceOf(IllegalStateException.class).hasMessageContaining("REPLAY_LIMIT");
    }

    @Test void anUnexpectedTrailingFragmentAlsoConsumesTheReadBudget() {
        teams.create(context,"One","#123456");checkpoints.checkpoint(1,CheckpointReason.PRE_IMPORT,current());
        jdbc.update("INSERT INTO organisation_history_checkpoint_fragment SELECT revision,reason,1,schema_version,byte_length,sha256,payload FROM organisation_history_checkpoint_fragment WHERE revision=1");
        var limited=new OrganisationHistoryReplayService(store,stateCodec,blobs,100,100,64*1024*1024,10_000,2);
        assertThatThrownBy(()->limited.stateAt(1)).isInstanceOf(IllegalStateException.class).hasMessageContaining("REPLAY_LIMIT");
        assertThat(replay.stateAt(1)).isEqualTo(current());
        assertThat(integrity.verifyCurrent().issues()).contains(OrganisationHistoryDiagnostics.Issue.CHECKPOINT_FALLBACK);
    }

    @Test void checkpointBytesAndFailedFallbackReadsConsumeTheSharedReplayBudget() {
        teams.create(context,"One","#123456");checkpoints.checkpoint(1,CheckpointReason.PRE_IMPORT,current());
        long bytes=jdbc.queryForObject("SELECT sum(byte_length) FROM organisation_history_checkpoint_fragment",Long.class);
        var limited=new OrganisationHistoryReplayService(store,stateCodec,blobs,100,100,bytes-1,10_000);
        assertThatThrownBy(()->limited.stateAt(1)).isInstanceOf(IllegalStateException.class).hasMessageContaining("REPLAY_LIMIT");
        jdbc.update("UPDATE organisation_history_checkpoint_fragment SET sha256=repeat('0',64) WHERE revision=1");
        var fallbackLimited=new OrganisationHistoryReplayService(store,stateCodec,blobs,100,100,bytes,10_000);
        assertThatThrownBy(()->fallbackLimited.stateAt(1)).isInstanceOf(IllegalStateException.class).hasMessageContaining("REPLAY_LIMIT");
    }

    @ParameterizedTest @ValueSource(strings={"unknown","duplicate","version","malformed","trailing"})
    void authenticatedBytesStillRequireStrictCompleteStateDecoding(String corruption) {
        teams.create(context,"One","#123456");checkpoints.checkpoint(1,CheckpointReason.PRE_IMPORT,current());
        String canonical=stateCodec.encode(current());
        String altered=switch(corruption) {
            case "unknown" -> canonical.substring(0,canonical.length()-1)+",\"unknown\":true}";
            case "duplicate" -> canonical.substring(0,canonical.length()-1)+",\"schemaVersion\":1}";
            case "version" -> canonical.replace("\"schemaVersion\":1","\"schemaVersion\":2");
            case "trailing" -> canonical+" {}";
            default -> "{";
        };
        byte[] bytes=altered.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        String sha=OrganisationHistoryStateCodec.sha256(bytes);
        jdbc.update("UPDATE organisation_history_checkpoint_fragment SET payload=?,byte_length=?,sha256=? WHERE revision=1",bytes,bytes.length,sha);
        String manifest=OrganisationHistoryEventCodec.wireMapper().writeValueAsString(java.util.Map.of("schemaVersion",1,"fragmentCount",1,"byteLength",bytes.length,"sha256",sha));
        jdbc.update("UPDATE organisation_history_checkpoint SET payload=?::jsonb WHERE revision=1",manifest);
        assertThat(replay.stateAt(1)).isEqualTo(current());
        assertThat(integrity.verifyCurrent().issues()).contains(OrganisationHistoryDiagnostics.Issue.CHECKPOINT_FALLBACK);
    }

    @ParameterizedTest @ValueSource(strings={
        "payload || '{\"unknown\":true}'::jsonb",
        "jsonb_set(payload,'{fragmentCount}','2')",
        "jsonb_set(payload,'{sha256}',to_jsonb(repeat('0',64)))",
        "jsonb_set(payload,'{schemaVersion}','2')"})
    void invalidManifestsCannotHideBehindValidFragments(String expression) {
        teams.create(context,"One","#123456");checkpoints.checkpoint(1,CheckpointReason.PRE_IMPORT,current());
        jdbc.update("UPDATE organisation_history_checkpoint SET payload="+expression+" WHERE revision=1");
        assertThat(replay.stateAt(1)).isEqualTo(current());
        assertThat(integrity.verifyCurrent().issues()).contains(OrganisationHistoryDiagnostics.Issue.CHECKPOINT_FALLBACK);
    }

    @Test void manifestAndFragmentsRemainInvisibleUntilTheirTransactionCommits() {
        teams.create(context,"One","#123456");var state=current();
        new org.springframework.transaction.support.TransactionTemplate(transactions).executeWithoutResult(status->{
            checkpoints.checkpoint(1,CheckpointReason.PRE_IMPORT,state);
            try(var executor=java.util.concurrent.Executors.newSingleThreadExecutor()) {
                assertThat(executor.submit(()->store.findCheckpoint(1,CheckpointReason.PRE_IMPORT).isEmpty()
                    && store.pageCheckpointFragments(1,CheckpointReason.PRE_IMPORT,-1).isEmpty()).get(10,java.util.concurrent.TimeUnit.SECONDS)).isTrue();
            } catch(Exception exception) {throw new AssertionError(exception);}
        });
        assertThat(store.findCheckpoint(1,CheckpointReason.PRE_IMPORT)).isPresent();
        assertThat(replay.stateAt(1)).isEqualTo(state);
    }
    @ParameterizedTest
    @ValueSource(strings={
        "DELETE FROM organisation_history_checkpoint_fragment WHERE revision=?",
        "UPDATE organisation_history_checkpoint_fragment SET fragment_index=fragment_index+1 WHERE revision=?",
        "UPDATE organisation_history_checkpoint_fragment SET sha256=repeat('0',64) WHERE revision=?",
        "UPDATE organisation_history_checkpoint_fragment SET byte_length=byte_length+1 WHERE revision=?",
        "UPDATE organisation_history_checkpoint_fragment SET schema_version=2 WHERE revision=?",
        "UPDATE organisation_history_checkpoint_fragment SET payload=decode('7b7d','hex') WHERE revision=?"})
    void damagedLaterFragmentFallsBackButBaselineBlocks(String corruption) {
        teams.create(context,"One","#123456");checkpoints.checkpoint(1,CheckpointReason.PRE_IMPORT,current());
        var expected=current();jdbc.update(corruption,1);
        assertThat(replay.stateAt(1)).isEqualTo(expected);
        assertThat(integrity.verifyCurrent().issues()).contains(OrganisationHistoryDiagnostics.Issue.CHECKPOINT_FALLBACK);
        jdbc.update(corruption,0);
        assertThatThrownBy(()->replay.stateAt(1)).isInstanceOf(IllegalStateException.class).hasMessageContaining("BASELINE");
    }
    @Test void fragmentsAreImmutableOrderedRowsAndManifestIsBounded() {
        var first=jdbc.queryForMap("SELECT * FROM organisation_history_checkpoint_fragment WHERE revision=0");
        assertThat(first.get("fragment_index")).isEqualTo(0L);
        assertThatThrownBy(()->jdbc.update("INSERT INTO organisation_history_checkpoint_fragment SELECT * FROM organisation_history_checkpoint_fragment WHERE revision=0"))
            .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
        assertThat(jdbc.queryForObject("SELECT octet_length(payload::text) FROM organisation_history_checkpoint WHERE revision=0",Integer.class)).isLessThan(1024);
    }
}
