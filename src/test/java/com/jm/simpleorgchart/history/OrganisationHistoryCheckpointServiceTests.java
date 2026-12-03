package com.jm.simpleorgchart.history;

import static org.assertj.core.api.Assertions.*;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionTemplate;

class OrganisationHistoryCheckpointServiceTests extends HistoryReplayTestSupport {
    @Test void legalArchivedStateBeyondWholeCheckpointLimitCanBeCheckpointedAndReplayed() {
        for(int i=1;i<=99;i++)teams.create(context,"Team "+i,"#123456");
        // A legal retained-data fixture: only 100 active custom fields; archived values have no aggregate cap.
        jdbc.execute("INSERT INTO profile_field_definition(id,stable_key,origin,custom_field_type,label,display_section,display_order,active,user_hideable,key_locked,type_locked,hideability_locked,deletion_locked) "
                +"SELECT md5('checkpoint-long'||n)::uuid,'checkpoint-long'||n,'CUSTOM','LONG_TEXT','Long '||n,'PROFILE',n,n<=100,true,true,true,false,false FROM generate_series(1,3000) n");
        jdbc.update("INSERT INTO person_custom_field_value(id,person_id,definition_id,custom_value_type,long_text_value) "
                +"SELECT md5('checkpoint-value'||n)::uuid,?,md5('checkpoint-long'||n)::uuid,'LONG_TEXT',repeat('漢',2000) FROM generate_series(1,3000) n",owner);
        var large=current();int low=1,high=3000;
        while(low<high) {int middle=(low+high)/2;if(canonicalBytes(prefix(large,middle))>OrganisationHistoryStore.MAX_CHECKPOINT_BYTES)high=middle;else low=middle+1;}
        int firstTooLarge=low;
        assertThat(canonicalBytes(prefix(large,firstTooLarge-1))).isLessThanOrEqualTo(OrganisationHistoryStore.MAX_CHECKPOINT_BYTES);
        jdbc.update("DELETE FROM person_custom_field_value WHERE definition_id IN (SELECT id FROM profile_field_definition WHERE origin='CUSTOM' AND display_order>?)",firstTooLarge);
        jdbc.update("DELETE FROM profile_field_definition WHERE origin='CUSTOM' AND display_order>?",firstTooLarge);
        var before=current();int bytes=canonicalBytes(before);
        System.out.println("Whole checkpoint legal boundary: retainedFields="+firstTooLarge+" activeFields=100 canonicalBytes="+bytes);
        assertThat(bytes).isGreaterThan(OrganisationHistoryStore.MAX_CHECKPOINT_BYTES);
        jdbc.execute("ALTER TABLE organisation_history_checkpoint_fragment ADD CONSTRAINT task8_partial_write CHECK (fragment_index<1)");
        try {
            assertThatThrownBy(()->checkpoints.checkpoint(99,CheckpointReason.PRE_IMPORT,before)).isInstanceOf(RuntimeException.class);
            assertThat(store.findCheckpoint(99,CheckpointReason.PRE_IMPORT)).isEmpty();
            assertThat(jdbc.queryForObject("SELECT count(*) FROM organisation_history_checkpoint_fragment WHERE revision=99",Long.class)).isZero();
        } finally {jdbc.execute("ALTER TABLE organisation_history_checkpoint_fragment DROP CONSTRAINT task8_partial_write");}
        checkpoints.checkpoint(99,CheckpointReason.PRE_IMPORT,before);
        assertThat(replay.stateAt(99)).isEqualTo(before);
        var manifest=store.findCheckpoint(99,CheckpointReason.PRE_IMPORT).orElseThrow().canonicalJson();
        checkpoints.checkpoint(99,CheckpointReason.PRE_IMPORT,before);
        assertThat(store.findCheckpoint(99,CheckpointReason.PRE_IMPORT).orElseThrow().canonicalJson()).isEqualTo(manifest);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM organisation_history_checkpoint_fragment WHERE revision=99",Long.class)).isEqualTo(17);
        assertThat(jdbc.queryForObject("SELECT sum(byte_length) FROM organisation_history_checkpoint_fragment WHERE revision=99",Long.class)).isEqualTo(bytes);
        assertThat(OrganisationHistoryEventCodec.wireMapper().readTree(stateCodec.write(before,fragment->{})))
            .isEqualTo(OrganisationHistoryEventCodec.wireMapper().readTree(manifest));
        // Swap complete, individually authentic fragments. The manifest's ordered stream digest must reject them.
        String swap="UPDATE organisation_history_checkpoint_fragment f SET payload=s.payload,sha256=s.sha256 FROM "
            +"(SELECT 1-fragment_index AS target,payload,sha256 FROM organisation_history_checkpoint_fragment WHERE revision=99 AND fragment_index IN (0,1)) s "
            +"WHERE f.revision=99 AND f.fragment_index=s.target";
        jdbc.update(swap);
        assertThatThrownBy(()->stateCodec.decode(store.findCheckpoint(99,CheckpointReason.PRE_IMPORT).orElseThrow(),store)).isInstanceOf(IllegalArgumentException.class);
        jdbc.update(swap);
        assertThat(replay.stateAt(99)).isEqualTo(before);
        // Remove the performance aid to exercise the original 100th-action schedule as well.
        jdbc.update("DELETE FROM organisation_history_checkpoint_fragment WHERE revision=99");
        jdbc.update("DELETE FROM organisation_history_checkpoint WHERE revision=99");
        jdbc.execute("ALTER TABLE organisation_history_checkpoint_fragment ADD CONSTRAINT task8_partial_write CHECK (fragment_index<1)");
        try {
            assertThatThrownBy(()->teams.create(context,"Rolled back periodic write","#123456")).isInstanceOf(RuntimeException.class);
            assertThat(current()).isEqualTo(before);assertThat(revision()).isEqualTo(99);assertThat(latest().revision()).isEqualTo(99);
            assertThat(store.findCheckpoint(100,CheckpointReason.PERIODIC)).isEmpty();
            assertThat(jdbc.queryForObject("SELECT count(*) FROM organisation_history_checkpoint_fragment WHERE revision=100",Long.class)).isZero();
        } finally {jdbc.execute("ALTER TABLE organisation_history_checkpoint_fragment DROP CONSTRAINT task8_partial_write");}
        teams.create(context,"Successful periodic write","#123456");
        assertThat(revision()).isEqualTo(100);
        assertThat(store.findCheckpoint(100,CheckpointReason.PERIODIC)).isPresent();
        assertThat(replay.stateAt(100)).isEqualTo(current());
        assertThat(jdbc.queryForObject("SELECT max(byte_length) FROM organisation_history_checkpoint_fragment",Integer.class))
            .isLessThanOrEqualTo(OrganisationHistoryStore.MAX_CHECKPOINT_BYTES);
    }

    private int canonicalBytes(OrganisationHistoryState state) {
        return OrganisationHistoryEventCodec.wireMapper().writeValueAsString(java.util.Map.of("schemaVersion",1,"state",state))
                .getBytes(java.nio.charset.StandardCharsets.UTF_8).length;
    }
    private OrganisationHistoryState prefix(OrganisationHistoryState state,int count) {
        var definitions=state.fieldDefinitions().stream().filter(d->d.origin()!=com.jm.simpleorgchart.profilefield.ProfileFieldOrigin.CUSTOM || d.displayOrder()<=count).toList();
        var ids=definitions.stream().map(OrganisationHistoryState.FieldDefinition::id).collect(java.util.stream.Collectors.toSet());
        var people=state.people().stream().map(p->new OrganisationHistoryState.Person(p.id(),p.fullName(),p.email(),p.positionId(),p.supplierName(),p.roles(),p.onboardingState(),p.profile(),
                p.customValues().stream().filter(v->ids.contains(v.definitionId())).toList(),p.hiddenFields(),p.photo())).toList();
        return new OrganisationHistoryState(state.setup(),people,state.positions(),state.teams(),state.jobRoles(),definitions);
    }
    @Test void missingScheduledCheckpointFallsBackAndReportsTheLostPerformanceAid() {
        for(int i=1;i<=100;i++)teams.create(context,"Team "+i,"#123456");
        jdbc.update("DELETE FROM organisation_history_checkpoint_fragment WHERE reason='PERIODIC'");
        jdbc.update("DELETE FROM organisation_history_checkpoint WHERE reason='PERIODIC'");
        assertThat(replay.stateAt(100)).isEqualTo(current());
        assertThat(integrity.verifyCurrent().issues()).contains(OrganisationHistoryDiagnostics.Issue.CHECKPOINT_FALLBACK);
    }
    @Test void recorderCreatesPeriodicSnapshotAtExactlyOneHundredOrdinaryChanges() {
        for(int i=1;i<=99;i++)teams.create(context,"Team "+i,"#123456");
        assertThat(store.loadCheckpointAtOrBefore(99).orElseThrow().reason()).isEqualTo(CheckpointReason.BASELINE);
        teams.create(context,"Team 100","#123456");
        var checkpoint=store.loadCheckpointAtOrBefore(100).orElseThrow();
        assertThat(checkpoint.reason()).isEqualTo(CheckpointReason.PERIODIC);assertThat(checkpoint.revision()).isEqualTo(100);
        assertThat(stateCodec.decode(checkpoint,store)).isEqualTo(current());assertThat(replay.stateAt(100)).isEqualTo(current());
        checkpoints.maybeCheckpointAfterOrdinary(100);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM organisation_history_checkpoint WHERE reason='PERIODIC'",Integer.class)).isEqualTo(1);
    }
    @Test void preImportSnapshotResetsIntervalAndControlChangesDoNotCount() {
        for(int i=1;i<=2;i++)teams.create(context,"Team "+i,"#123456");
        checkpoints.checkpoint(2,CheckpointReason.PRE_IMPORT,current());
        var target=latest();control(target,false);control(target,true);
        for(int i=3;i<=101;i++)teams.create(context,"Team "+i,"#123456");
        assertThat(store.loadCheckpointAtOrBefore(revision()).orElseThrow().reason()).isEqualTo(CheckpointReason.PRE_IMPORT);
        teams.create(context,"Team 102","#123456");
        assertThat(store.loadCheckpointAtOrBefore(revision()).orElseThrow().revision()).isEqualTo(104);
    }
    @Test void checkpointAndLiveChangeRollBackTogetherIfPersistenceFails() {
        for(int i=1;i<=99;i++)teams.create(context,"Team "+i,"#123456");
        var before=current();
        jdbc.execute("ALTER TABLE organisation_history_checkpoint ADD CONSTRAINT task8_reject_periodic CHECK (reason<>'PERIODIC')");
        try {
            assertThatThrownBy(()->teams.create(context,"Rejected","#123456")).isInstanceOf(RuntimeException.class);
            assertThat(current()).isEqualTo(before);assertThat(revision()).isEqualTo(99);assertThat(latest().revision()).isEqualTo(99);
        } finally {jdbc.execute("ALTER TABLE organisation_history_checkpoint DROP CONSTRAINT task8_reject_periodic");}
    }
    @Test void rejectsMismatchedRevisionStateAndCannotReplaceBaseline() {
        var zero=current();teams.create(context,"One","#123456");
        assertThatThrownBy(()->checkpoints.checkpoint(0,CheckpointReason.PRE_IMPORT,current())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(()->checkpoints.checkpoint(1,CheckpointReason.PRE_IMPORT,zero)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(()->checkpoints.checkpoint(1,CheckpointReason.BASELINE,current())).isInstanceOf(IllegalArgumentException.class);
    }
}
