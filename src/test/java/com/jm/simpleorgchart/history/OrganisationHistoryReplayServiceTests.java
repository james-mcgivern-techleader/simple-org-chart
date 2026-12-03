package com.jm.simpleorgchart.history;

import static org.assertj.core.api.Assertions.*;
import java.time.Instant;
import java.sql.Timestamp;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.beans.factory.annotation.Autowired;
import com.jm.simpleorgchart.profilefield.*;
import com.jm.simpleorgchart.personprofile.*;

@ExtendWith(OutputCaptureExtension.class)
class OrganisationHistoryReplayServiceTests extends HistoryReplayTestSupport {
    @Autowired CustomFieldDefinitionService fields;
    @Autowired CustomProfileValueService values;
    @Autowired OrganisationHistoryBlobStore retainedPhotos;

    @Test void aLargeSingleChangeSetReplaysAcrossEventPageBoundaries() {
        var options=java.util.stream.IntStream.range(0,40).mapToObj(i->new CustomFieldDefinitionCommand.Option(null,"Option "+i,i,true)).toList();
        fields.create(context,new CustomFieldDefinitionCommand("paged",CustomFieldType.MULTI_SELECT,"Paged",null,"custom",0,true,true,options));
        assertThat(store.findEvents(latest().id())).hasSize(41);
        assertThat(replay.stateAt(1)).isEqualTo(current());
    }

    @Test void replayBudgetsFailExplicitlyAndCheckpointBoundsTheWork() {
        teams.create(context,"One","#123456");var one=current();location("London");
        var limited=new OrganisationHistoryReplayService(store,stateCodec,retainedPhotos,100,1,64*1024*1024,10_000);
        assertThatThrownBy(()->limited.stateAt(2)).isInstanceOf(IllegalStateException.class).hasMessageContaining("REPLAY_LIMIT");
        new org.springframework.transaction.support.TransactionTemplate(transactions).executeWithoutResult(status->store.appendCheckpoint(1,CheckpointReason.PRE_IMPORT,stateCodec.encode(one)));
        assertThat(limited.stateAt(2)).isEqualTo(current());
        assertThatThrownBy(()->new OrganisationHistoryReplayService(store,stateCodec,retainedPhotos,1,100,64*1024*1024,10_000).stateAt(2))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("REPLAY_LIMIT");
        assertThatThrownBy(()->new OrganisationHistoryReplayService(store,stateCodec,retainedPhotos,100,100,1,10_000).stateAt(2))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("REPLAY_LIMIT");
    }

    @Test void profileCataloguePrivacyAndPhotosReplayAcrossCheckpointAndDeletion() {
        var field=fields.create(context,new CustomFieldDefinitionCommand("focus",CustomFieldType.LONG_TEXT,"Focus",null,"custom",0,true,true,List.of()));
        values.replaceActiveValues(context,owner,List.of(new CustomProfileValueCommand.LongText(field.getId(),"Retained value")));
        var profile=new StandardProfileCommand(null,null,"London",null,null,null,null,List.of(),List.of(),List.of());
        profiles.replaceDocument(context,owner,profile,java.util.Set.of(field.getId()),profiles.read(owner).version(),java.util.Set.of(field.getId()),null);
        byte[] bytes={1,2,3};photos.replace(context,owner,new ProcessedPhoto(bytes,OrganisationHistoryBlobStoreTests.digest(bytes)));
        long captured=revision();var expected=current();checkpoints.checkpoint(captured,CheckpointReason.PRE_IMPORT,expected);
        fields.deactivate(context,field.getId(),field.getVersion());photos.delete(context,owner);
        assertThat(replay.stateAt(captured)).isEqualTo(expected);assertThat(replay.stateAt(revision())).isEqualTo(current());
        assertThat(integrity.verifyCurrent().healthy()).isTrue();
    }

    @Test void corruptRetainedBytesAndWrongEventSizeBlockReplay() {
        byte[] bytes={1,2,3};String digest=OrganisationHistoryBlobStoreTests.digest(bytes);
        photos.replace(context,owner,new ProcessedPhoto(bytes,digest));
        jdbc.update("UPDATE organisation_change_event SET payload=jsonb_set(payload,'{currentPhoto,processedByteSize}','4') WHERE stable_type='profile.photo-added'");
        assertThatThrownBy(()->replay.stateAt(revision())).isInstanceOf(IllegalStateException.class).hasMessageContaining("BLOB");
        jdbc.update("UPDATE organisation_change_event SET payload=jsonb_set(payload,'{currentPhoto,processedByteSize}','3') WHERE stable_type='profile.photo-added'");
        jdbc.execute("ALTER TABLE organisation_history_blob DROP CONSTRAINT ck_history_blob_hash");
        try {
            jdbc.update("UPDATE organisation_history_blob SET image_bytes=?",new byte[]{9,9,9});
            assertThatThrownBy(()->replay.stateAt(revision())).isInstanceOf(IllegalStateException.class).hasMessageContaining("BLOB");
        } finally {
            jdbc.update("UPDATE organisation_history_blob SET image_bytes=?",bytes);
            jdbc.execute("ALTER TABLE organisation_history_blob ADD CONSTRAINT ck_history_blob_hash CHECK (encode(sha256(image_bytes),'hex')=digest)");
        }
    }
    @Test void reconstructsBaselineAndEveryPublicCommandBoundaryInEventOrder() {
        var baseline=current(); var team=teams.create(context,"Platform","#123456");var one=current();
        location("London");var two=current();teams.replace(context,team.getId(),"New platform","#654321");var three=current();
        assertThat(replay.stateAt(0)).isEqualTo(baseline);
        assertThat(replay.stateAt(1)).isEqualTo(one);assertThat(replay.stateAt(2)).isEqualTo(two);assertThat(replay.stateAt(3)).isEqualTo(three);
        assertThatThrownBy(()->replay.stateAt(-1)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(()->replay.stateAt(4)).isInstanceOf(IllegalArgumentException.class);
    }
    @Test void resolvesInstantsInclusivelyAndUsesRevisionForTimestampTies() {
        var start=Instant.parse("2026-01-01T00:00:00Z");
        jdbc.update("UPDATE organisation_change_set SET committed_at=? WHERE revision=0",Timestamp.from(start));
        teams.create(context,"One","#123456");roles.create(context,"Two");
        jdbc.update("UPDATE organisation_change_set SET committed_at=? WHERE revision>0",Timestamp.from(start.plusSeconds(10)));
        assertThat(replay.resolveAtOrBefore(start).revision()).isZero();
        assertThat(replay.resolveAtOrBefore(start.plusSeconds(9)).revision()).isZero();
        var boundary=replay.resolveAtOrBefore(start.plusSeconds(10));
        assertThat(boundary.revision()).isEqualTo(2);assertThat(boundary.committedAt()).isEqualTo(start.plusSeconds(10));
        assertThat(boundary.changeSetId()).isEqualTo(latest().id());
        assertThatThrownBy(()->replay.resolveAtOrBefore(start.minusNanos(1))).isInstanceOf(IllegalArgumentException.class);
    }
    @Test void latestValidCheckpointSkipsEarlierPayloadApplication() {
        teams.create(context,"One","#123456");var one=current();checkpoints.checkpoint(1,CheckpointReason.PRE_IMPORT,one);
        location("London");var expected=current();
        // Known-type historical corruption before a usable snapshot is detected by a full integrity audit, not suffix replay.
        jdbc.update("UPDATE organisation_change_event SET payload='{}'::jsonb WHERE change_set_id=(SELECT id FROM organisation_change_set WHERE revision=1)");
        assertThat(replay.stateAt(2)).isEqualTo(expected);
    }
    @ParameterizedTest @ValueSource(strings={"payload='{}'::jsonb","schema_version=99"})
    void invalidLaterCheckpointFallsBackToBaseline(String corruption,CapturedOutput output) {
        teams.create(context,"Private team name","#123456");checkpoints.checkpoint(1,CheckpointReason.PRE_IMPORT,current());location("Private location");
        jdbc.update("UPDATE organisation_history_checkpoint SET "+corruption+" WHERE revision=1");
        assertThat(replay.stateAt(2)).isEqualTo(current());
        assertThat(output.getOut()).contains("outcome=CHECKPOINT_FALLBACK").doesNotContain("Private team name","Private location");
        assertThat(integrity.verifyCurrent().issues()).contains(OrganisationHistoryDiagnostics.Issue.CHECKPOINT_FALLBACK);
    }
    @ParameterizedTest @ValueSource(strings={"UPDATE organisation_history_checkpoint SET payload='{}'::jsonb WHERE reason='BASELINE'","DELETE FROM organisation_history_checkpoint WHERE reason='BASELINE'"})
    void baselineIsAlwaysRequiredEvenWhenNewerSnapshotExists(String corruption) {
        teams.create(context,"One","#123456");checkpoints.checkpoint(1,CheckpointReason.PRE_IMPORT,current());
        if(corruption.startsWith("DELETE"))jdbc.update("DELETE FROM organisation_history_checkpoint_fragment WHERE reason='BASELINE'");
        jdbc.update(corruption);
        assertThatThrownBy(()->replay.stateAt(1)).isInstanceOf(IllegalStateException.class).hasMessageContaining("BASELINE");
    }
    @ParameterizedTest @ValueSource(strings={"schema_version=99","stable_type='unknown.event'"})
    void unknownEventContractBlocksEvenWhenCheckpointCoversIt(String corruption) {
        teams.create(context,"One","#123456");checkpoints.checkpoint(1,CheckpointReason.PRE_IMPORT,current());
        jdbc.update("UPDATE organisation_change_event SET "+corruption);
        assertThatThrownBy(()->replay.stateAt(1)).isInstanceOf(IllegalStateException.class).hasMessageContaining("EVENT");
    }
    @Test void missingEventSequenceAndEmptyChangeSetCannotYieldPartialState() {
        location("London");
        jdbc.update("UPDATE organisation_change_event SET event_sequence=event_sequence+1");
        assertThatThrownBy(()->replay.stateAt(1)).isInstanceOf(IllegalStateException.class).hasMessageContaining("SEQUENCE");
        jdbc.update("DELETE FROM organisation_change_event");
        assertThatThrownBy(()->replay.stateAt(1)).isInstanceOf(IllegalStateException.class).hasMessageContaining("SEQUENCE");
    }
    @Test void missingRevisionCannotYieldPartialState() {
        teams.create(context,"One","#123456");roles.create(context,"Two");
        jdbc.update("UPDATE organisation_change_set SET parent_change_set_id=(SELECT id FROM organisation_change_set WHERE revision=0),parent_revision=0 WHERE revision=2");
        jdbc.update("DELETE FROM organisation_change_event WHERE change_set_id=(SELECT id FROM organisation_change_set WHERE revision=1)");
        jdbc.update("DELETE FROM organisation_change_set WHERE revision=1");
        assertThatThrownBy(()->replay.stateAt(2)).isInstanceOf(IllegalStateException.class).hasMessageContaining("REVISION");
    }
    @Test void concreteControlEventsReplayWithoutReinterpretingTheOriginalAction() {
        var baseline=current();teams.create(context,"One","#123456");var one=current();var target=latest();
        control(target,false);assertThat(replay.stateAt(2)).isEqualTo(baseline);
        control(target,true);assertThat(replay.stateAt(3)).isEqualTo(one);
    }
    @Test void missingPhotoBlobBlocksRequiredState() {
        byte[] bytes={1,2,3};
        String digest;
        try {digest=java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(bytes));}
        catch(java.security.NoSuchAlgorithmException exception){throw new AssertionError(exception);}
        photos.replace(context,owner,new com.jm.simpleorgchart.personprofile.ProcessedPhoto(bytes,digest));var withPhoto=current();
        assertThat(replay.stateAt(revision())).isEqualTo(withPhoto);
        jdbc.update("DELETE FROM organisation_history_blob");
        assertThatThrownBy(()->replay.stateAt(revision())).isInstanceOf(IllegalStateException.class).hasMessageContaining("BLOB");
        assertThat(integrity.verifyCurrent().issues()).contains(OrganisationHistoryDiagnostics.Issue.REPLAY_BLOCKED);
    }
}
