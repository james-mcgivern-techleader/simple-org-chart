package com.jm.simpleorgchart.history;

import static org.assertj.core.api.Assertions.*;
import java.util.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import com.jm.simpleorgchart.importworkflow.*;
import com.jm.simpleorgchart.orgimport.*;
import com.jm.simpleorgchart.userimport.*;

@ExtendWith(OutputCaptureExtension.class)
class ImportHistoryComponentTests extends HistoryReplayTestSupport {
    @Autowired UserImportConfirmationApplier csvApplier;
    @Autowired OrganisationImportConfirmationApplier jsonApplier;
    @Autowired UserImportSnapshotReader csvSnapshots;
    @Autowired OrganisationDataSnapshotReader jsonSnapshots;
    @BeforeEach void receipts(){jdbc.update("DELETE FROM user_import_confirmation_receipt");jdbc.update("DELETE FROM organisation_import_confirmation_receipt");}

    @Test void setupOnlyCommandsCannotBypassPostBaselineHistory(){
        var before=current();var history=historyRows();
        assertThatThrownBy(()->roles.createDuringSetup(owner,"Bypass")).isInstanceOf(RuntimeException.class);
        assertThatThrownBy(()->teams.createDuringSetup(owner,"Bypass","#123456")).isInstanceOf(RuntimeException.class);
        assertThat(current()).isEqualTo(before);assertThat(historyRows()).isEqualTo(history);
    }

    @ParameterizedTest @ValueSource(booleans={false,true})
    void effectiveConfirmationRecordsSourceCountsAndLockedPreImportStateAndReplays(boolean json, CapturedOutput output){
        var before=current();var command=command(json);long revision=revision();
        confirm(command);var change=latest();
        assertThat(change.revision()).isEqualTo(revision+1);
        assertThat(change.actorId()).isEqualTo(owner);assertThat(change.actorDisplayName()).isEqualTo("Replay owner");
        assertThat(change.source()).isEqualTo(json?OrganisationChangeSource.ORGANISATION_JSON_IMPORT:OrganisationChangeSource.CSV_USER_IMPORT);
        assertThat(change.importPreviewId()).isEqualTo(previewId(command));assertThat(change.receiptId()).isEqualTo(key(command));assertThat(change.commandId()).isEqualTo(key(command));
        assertThat(change.summaryArguments()).containsEntry("createdPeople","2").containsEntry("createdPositions","2").containsEntry("rowCount","2");
        assertThat(change.summaryArguments().values()).allMatch(v->v.matches("[0-9]+"));
        var checkpoint=store.findCheckpoint(revision,CheckpointReason.PRE_IMPORT).orElseThrow();
        assertThat(stateCodec.decode(checkpoint,store,fragment->{})).isEqualTo(before);
        assertThat(store.findEvents(change.id()).stream().map(codec::decode).map(e->e.subject().type()))
                .containsExactly("team","job-role","position","position","person","person");
        assertThat(replay.stateAt(change.revision())).isEqualTo(current());
        assertThat(integrity.verifyCurrent().healthy()).isTrue();
        var count=historyRows();confirm(command);assertThat(historyRows()).isEqualTo(count);
        assertThat(output.getAll()).doesNotContain("lead@example.com", "report@example.com", "New role");
        assertThat(output.getAll()).contains("operation=import outcome=COMMITTED", "operation=checkpoint outcome=COMMITTED", "correlation=").doesNotContain(key(command).toString());
        assertThat(output.getAll().lines().filter(line->line.contains("operation=import ")||line.contains("operation=checkpoint ")))
                .allSatisfy(line->assertThat(line).contains("revision=","eventCount=","elapsedMs=","correlation=").doesNotContain("Lead","Report","payload","orgVersion"));
    }

    @ParameterizedTest @ValueSource(booleans={false,true})
    void noopConfirmationAndReplayLeaveLedgerCheckpointAndCursorUnchanged(boolean json){
        confirm(command(json));var command=command(json);var before=historyRows();var state=current();
        confirm(command);assertThat(current()).isEqualTo(state);assertThat(historyRows()).isEqualTo(before);
        confirm(command);assertThat(historyRows()).isEqualTo(before);
    }

    @ParameterizedTest @ValueSource(booleans={false,true})
    void staleConfirmationCannotWriteCheckpointOrReceipt(boolean json){
        var command=command(json);teams.create(context,"Intervening","#abcdef");var before=historyRows();var state=current();
        assertThatThrownBy(()->confirm(command)).isInstanceOf(ImportProtocolException.class);
        assertThat(historyRows()).isEqualTo(before);assertThat(current()).isEqualTo(state);assertThat(receiptCount(json)).isZero();
    }

    @ParameterizedTest @ValueSource(booleans={false,true})
    void eventFailureRollsBackImportCheckpointReceiptAndCursor(boolean json){failureRollsBack(json,"organisation_change_event","event_sequence >= 0 AND false");}
    @ParameterizedTest @ValueSource(booleans={false,true})
    void checkpointFailureRollsBackImportReceiptAndCursor(boolean json){failureRollsBack(json,"organisation_history_checkpoint_fragment","reason <> 'PRE_IMPORT'");}
    @ParameterizedTest @ValueSource(booleans={false,true})
    void receiptFailureRollsBackImportCheckpointAndEvents(boolean json){failureRollsBack(json,json?"organisation_import_confirmation_receipt":"user_import_confirmation_receipt","false");}

    @Test void occupiedPositionSwapAndReportingReversalReplayAsOneValidatedChangeSet(){
        confirm(command(true));var before=current();
        var lead=users.findByEmail(com.jm.simpleorgchart.user.EmailAddress.of("lead@example.com")).orElseThrow();
        var report=users.findByEmail(com.jm.simpleorgchart.user.EmailAddress.of("report@example.com")).orElseThrow();
        var ownerPosition=users.findById(owner).orElseThrow().getPositionId();
        var change=jsonCommand(new OrganisationDocumentV1(1,List.of(),List.of(),List.of(
                new OrganisationDocumentV1.PositionEntry(lead.getPositionId().toString(),"New role","Imported",report.getPositionId().toString(),"report@example.com"),
                new OrganisationDocumentV1.PositionEntry(report.getPositionId().toString(),"New role","Imported",ownerPosition.toString(),"lead@example.com")),
                List.of(new OrganisationDocumentV1.PersonEntry("Lead","lead@example.com",null,false),new OrganisationDocumentV1.PersonEntry("Report","report@example.com",null,false))));
        confirm(change);var after=current();var events=store.findEvents(latest().id()).stream().map(codec::decode).toList();var reducer=new OrganisationHistoryReducer();
        assertThat(reducer.applyChangeSet(before,events)).isEqualTo(after);
        assertThat(reducer.applyChangeSet(after,events.reversed().stream().map(OrganisationHistoryEvent::inverse).toList())).isEqualTo(before);
        assertThatThrownBy(()->reducer.applyChangeSet(after,events))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Event previous snapshot does not match state");
        assertThat(replay.stateAt(revision())).isEqualTo(after);assertThat(integrity.verifyCurrent().healthy()).isTrue();
        var occupancy=events.stream().filter(e->e instanceof com.jm.simpleorgchart.history.event.PersonHistoryEvent.PositionChanged).toList();
        assertThat(occupancy).hasSize(2);
        assertThatThrownBy(()->reducer.apply(before,occupancy.getFirst())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(()->reducer.applyChangeSet(before,List.of(occupancy.getFirst()))).isInstanceOf(IllegalArgumentException.class);
        var cyclicIntermediate=events.stream()
                .filter(e->e instanceof com.jm.simpleorgchart.history.event.PositionHistoryEvent.ManagerChanged)
                .map(e->(com.jm.simpleorgchart.history.event.PositionHistoryEvent.ManagerChanged)e)
                .filter(e->e.current().id().equals(lead.getPositionId())).findFirst().orElseThrow();
        assertThatThrownBy(()->reducer.applyChangeSet(before,List.of(cyclicIntermediate))).isInstanceOf(IllegalArgumentException.class);
    }

    private void failureRollsBack(boolean json,String table,String check){
        var command=command(json);var before=historyRows();var state=current();
        jdbc.execute("ALTER TABLE "+table+" ADD CONSTRAINT test_import_history_failure CHECK ("+check+") NOT VALID");
        try{assertThatThrownBy(()->confirm(command)).isInstanceOf(RuntimeException.class);}
        finally{jdbc.execute("ALTER TABLE "+table+" DROP CONSTRAINT test_import_history_failure");}
        assertThat(current()).isEqualTo(state);assertThat(historyRows()).isEqualTo(before);assertThat(receiptCount(json)).isZero();
        confirm(command);assertThat(replay.stateAt(revision())).isEqualTo(current());
    }
    private Object command(boolean json){
        if(!json)return HistoryImportFixtures.csv(owner,"Name,Email,Role,Manager,Team\nLead,lead@example.com,New role,replay@example.com,Imported\nReport,report@example.com,New role,lead@example.com,Imported\n",csvSnapshots.read());
        UUID lead=UUID.nameUUIDFromBytes("lead".getBytes()),report=UUID.nameUUIDFromBytes("report".getBytes());
        var ownerPosition=users.findById(owner).orElseThrow().getPositionId();
        return jsonCommand(new OrganisationDocumentV1(1,List.of(new OrganisationDocumentV1.TeamEntry("Imported","#112233")),List.of(new OrganisationDocumentV1.JobRoleEntry("New role")),
                List.of(new OrganisationDocumentV1.PositionEntry(report.toString(),"New role","Imported",lead.toString(),"report@example.com"),new OrganisationDocumentV1.PositionEntry(lead.toString(),"New role","Imported",ownerPosition.toString(),"lead@example.com")),
                List.of(new OrganisationDocumentV1.PersonEntry("Lead","lead@example.com",null,false),new OrganisationDocumentV1.PersonEntry("Report","report@example.com",null,false))));
    }
    private OrganisationImportConfirmationCommand jsonCommand(OrganisationDocumentV1 document){
        var snapshot=jsonSnapshots.read();var evaluated=new OrganisationImportEngine().evaluate(owner,document,OrganisationExistingEmailStrategy.REPLACE,Map.of(),snapshot);
        assertThat(evaluated).isInstanceOf(OrganisationImportEvaluation.Accepted.class);
        var preview=new StoredOrganisationImportPreview(UUID.randomUUID(),owner,document,OrganisationExistingEmailStrategy.REPLACE,snapshot,Map.of(),evaluated,false);
        var tag=StrongEtag.parse(OrganisationImportPreviewEtag.from(new OrganisationImportPreviewView(preview,snapshot.organisationRevision())));
        return new OrganisationImportConfirmationCommand(owner,new ImportIdempotencyKey(UUID.randomUUID()),ConfirmationFingerprint.from(preview.id(),tag),tag,preview);
    }
    private void confirm(Object command){if(command instanceof UserImportConfirmationCommand c)csvApplier.confirm(c);else jsonApplier.confirm((OrganisationImportConfirmationCommand)command);}
    private UUID key(Object command){return command instanceof UserImportConfirmationCommand c?c.idempotencyKey().value():((OrganisationImportConfirmationCommand)command).idempotencyKey().value();}
    private UUID previewId(Object command){return command instanceof UserImportConfirmationCommand c?c.preview().id():((OrganisationImportConfirmationCommand)command).preview().id();}
    private int receiptCount(boolean json){return jdbc.queryForObject("SELECT count(*) FROM "+(json?"organisation":"user")+"_import_confirmation_receipt",Integer.class);}
    private List<String> historyRows(){return List.of("application_setup","organisation_change_set","organisation_change_event","organisation_history_checkpoint","organisation_history_checkpoint_fragment","organisation_history_cursor").stream().map(t->jdbc.queryForObject("SELECT coalesce(jsonb_agg(to_jsonb(t) ORDER BY to_jsonb(t)::text)::text,'[]') FROM "+t+" t",String.class)).toList();}
}
