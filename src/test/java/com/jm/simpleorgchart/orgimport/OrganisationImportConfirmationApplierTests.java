package com.jm.simpleorgchart.orgimport;

import static org.assertj.core.api.Assertions.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import com.jm.simpleorgchart.user.UserOnboardingState;

class OrganisationImportConfirmationApplierTests extends OrganisationConfirmationTestSupport {
	@Autowired OrganisationImportConfirmationApplier applier;

	@Test void createsCataloguesBeforePeopleAndAssignsForwardManagersPreservingOmittedRecordsAndIdentity() {
		var before = snapshots.read().snapshot();
		var identity = database().get(5);
		var preview = preview(changingDocument());
		var result = applier.confirm(command(preview)).result();
		assertThat(result).isEqualTo(new OrganisationImportConfirmationResult(preview.id(),2,1,1,1,1,1));
		assertThat(required("report@example.com").getManagerId()).isEqualTo(required("lead@example.com").getId());
		assertThat(required("lead@example.com").getManagerId()).isEqualTo(admin.getId());
		assertThat(required("replace@example.com").getManagerId()).isEqualTo(required("report@example.com").getId());
		assertThat(required("replace@example.com").getOnboardingState()).isEqualTo(UserOnboardingState.COMPLETE);
		assertThat(required("report@example.com").getOnboardingState()).isEqualTo(UserOnboardingState.PROFILE_PENDING);
		assertThat(teams.findById(team.getId()).orElseThrow().getColour()).isEqualTo("#445566");
		assertThat(snapshots.read().snapshot().people()).contains(before.people().stream().filter(p->p.id().equals(omitted.getId())).findFirst().orElseThrow());
		assertThat(database().get(5)).isEqualTo(identity);
		assertThat(receipts.count()).isEqualTo(1);
		assertThat(revision()).isEqualTo(1);
	}

	@Test void staleRevisionWrongEtagAndForgedFingerprintCannotWrite() {
		var preview = preview(changingDocument()); var before = database(); var command = command(preview);
		var wrong = OrganisationImportStrongEtag.parse("\"wrong\"");
		assertThatThrownBy(() -> applier.confirm(new OrganisationImportConfirmationCommand(admin.getId(), key,
			OrganisationImportConfirmationFingerprint.from(preview.id(),wrong),wrong,preview))).isInstanceOf(OrganisationImportConfirmationPreconditionException.class);
		assertThatThrownBy(() -> applier.confirm(new OrganisationImportConfirmationCommand(admin.getId(), key,
			OrganisationImportConfirmationFingerprint.from(UUID.randomUUID(),command.ifMatch()),command.ifMatch(),preview))).isInstanceOf(OrganisationImportConfirmationPreconditionException.class);
		assertThat(database()).isEqualTo(before);
		jdbc.update("UPDATE application_setup SET organisation_revision=1"); before=database();
		assertThatThrownBy(() -> applier.confirm(command)).isInstanceOf(OrganisationImportConfirmationPreconditionException.class);
		assertThat(database()).isEqualTo(before);
	}

	@Test void corruptedProposalCannotChangeActorOrRemoveOmittedRecords() {
		var preview = preview(changingDocument());
		var accepted = (OrganisationImportEvaluation.Accepted)preview.evaluation(); var p=accepted.proposal();
		var broken = new OrganisationImportProposal(UUID.randomUUID(),p.baseline(),p.newTeams(),p.teamColourUpdates(),p.newJobRoles(),p.newPeople(),p.replacements(),p.skippedPeople(),p.unchangedPeople(),p.expectedState());
		var corrupt = new StoredOrganisationImportPreview(preview.id(),preview.actorId(),preview.document(),preview.existingEmailStrategy(),preview.snapshot(),preview.teamColourDecisions(),new OrganisationImportEvaluation.Accepted(broken,accepted.review()),false);
		var before=database();
		assertThatThrownBy(() -> applier.confirm(command(corrupt))).isInstanceOf(RuntimeException.class);
		assertThat(database()).isEqualTo(before);
	}

	@ParameterizedTest
	@CsvSource({"team, INSERT", "job_role, INSERT", "team, UPDATE", "app_user, INSERT", "app_user, UPDATE", "application_setup, UPDATE", "organisation_import_confirmation_receipt, INSERT"})
	void everyPersistencePhaseFailureRollsBackAllTables(String table,String operation) {
		var command=command(preview(changingDocument())); var before=database();
		jdbc.execute("CREATE FUNCTION reject_org_confirmation() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RAISE EXCEPTION 'injected persistence failure'; END $$");
		jdbc.execute("CREATE TRIGGER reject_org_confirmation BEFORE "+operation+" ON "+table+" FOR EACH ROW EXECUTE FUNCTION reject_org_confirmation()");
		try {
			assertThatThrownBy(() -> applier.confirm(command)).isInstanceOf(RuntimeException.class);
			assertThat(database()).isEqualTo(before);
		} finally { jdbc.execute("DROP TRIGGER reject_org_confirmation ON "+table); jdbc.execute("DROP FUNCTION reject_org_confirmation()"); }
	}

	@Test void persistedMismatchFromDatabaseTriggerIsDetectedAndRolledBack() {
		var command=command(preview(changingDocument())); var before=database();
		jdbc.execute("CREATE FUNCTION corrupt_org_confirmation() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN NEW.full_name := 'Unexpected'; RETURN NEW; END $$");
		jdbc.execute("CREATE TRIGGER corrupt_org_confirmation BEFORE INSERT OR UPDATE ON app_user FOR EACH ROW EXECUTE FUNCTION corrupt_org_confirmation()");
		try {
			assertThatThrownBy(() -> applier.confirm(command)).isInstanceOf(IllegalStateException.class);
			assertThat(database()).isEqualTo(before);
		} finally { jdbc.execute("DROP TRIGGER corrupt_org_confirmation ON app_user"); jdbc.execute("DROP FUNCTION corrupt_org_confirmation()"); }
	}

	@ParameterizedTest
	@CsvSource({"app_user, full_name, Unexpected omitted person", "team, colour, #ffffff", "job_role, name, Unexpected omitted role"})
	void appliedValidatorRejectsCollateralChangesToOmittedRecords(String table, String column, String value) {
		UUID id=table.equals("app_user")?omitted.getId():table.equals("team")
			? teams.saveAndFlush(com.jm.simpleorgchart.team.Team.create("Omitted team", "#abcdef")).getId() : role.getId();
		var command=command(preview(changingDocument())); var before=database();
		jdbc.execute("CREATE FUNCTION corrupt_omitted() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN UPDATE "+table+" SET "+column+"='"+value+"' WHERE id='"+id+"'; RETURN NEW; END $$");
		jdbc.execute("CREATE TRIGGER corrupt_omitted AFTER UPDATE ON app_user FOR EACH ROW WHEN (NEW.email = 'replace@example.com') EXECUTE FUNCTION corrupt_omitted()");
		try {
			assertThatThrownBy(() -> applier.confirm(command)).isInstanceOf(IllegalStateException.class).hasMessage("Applied organisation import is invalid");
			assertThat(database()).isEqualTo(before);
		} finally {jdbc.execute("DROP TRIGGER corrupt_omitted ON app_user");jdbc.execute("DROP FUNCTION corrupt_omitted()");}
	}

	@Test void replacementFailureAfterManagerAssignmentsRollsBackEveryPhase() {
		var command=command(preview(changingDocument())); var before=database();
		jdbc.execute("CREATE FUNCTION reject_replacement() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RAISE EXCEPTION 'replacement failure'; END $$");
		jdbc.execute("CREATE TRIGGER reject_replacement BEFORE UPDATE ON app_user FOR EACH ROW WHEN (NEW.email = 'replace@example.com') EXECUTE FUNCTION reject_replacement()");
		try {
			assertThatThrownBy(() -> applier.confirm(command)).isInstanceOf(RuntimeException.class);
			assertThat(database()).isEqualTo(before);
		} finally {jdbc.execute("DROP TRIGGER reject_replacement ON app_user");jdbc.execute("DROP FUNCTION reject_replacement()");}
	}

	@Test void proposalWithSelfDemotionIsRejectedBeforeAnyCatalogueWrite() {
		var original=preview(changingDocument()); var accepted=(OrganisationImportEvaluation.Accepted)original.evaluation(); var p=accepted.proposal();
		var people=p.expectedState().people().stream().map(person -> {
			if (!person.reference().equals(new OrganisationImportReference.Existing(admin.getId()))) return person;
			return new ProposedOrganisationPerson(person.reference(),person.sourceIndex(),person.fullName(),person.email(),person.manager(),person.team(),person.jobRole(),person.supplierName(),Set.of(com.jm.simpleorgchart.user.UserRole.USER),person.onboardingState());
		}).toList();
		var forged=new OrganisationImportProposal(p.actorId(),p.baseline(),p.newTeams(),p.teamColourUpdates(),p.newJobRoles(),p.newPeople(),p.replacements(),p.skippedPeople(),p.unchangedPeople(),new OrganisationImportProposal.ExpectedState(p.expectedState().teams(),p.expectedState().jobRoles(),people));
		var invalid=new StoredOrganisationImportPreview(original.id(),original.actorId(),original.document(),original.existingEmailStrategy(),original.snapshot(),original.teamColourDecisions(),new OrganisationImportEvaluation.Accepted(forged,accepted.review()),false);
		var before=database();
		assertThatThrownBy(() -> applier.confirm(command(invalid))).isInstanceOf(IllegalStateException.class).hasMessage("Organisation import proposal is invalid");
		assertThat(database()).isEqualTo(before);
	}

	@Test void independentAppliedValidatorChecksEntireCatalogueAndOmittedPeople() {
		var preview=preview(new OrganisationDocumentV1(1,List.of(),List.of(),List.of()));
		var proposal=((OrganisationImportEvaluation.Accepted)preview.evaluation()).proposal(); var actual=preview.snapshot().snapshot();
		var validator=new AppliedOrganisationImportValidator();
		var refs=new AppliedOrganisationImportValidator.AppliedReferences(Map.of(),Map.of(),Map.of());
		validator.validate(proposal,refs,actual);
		assertThatThrownBy(() -> validator.validate(proposal,refs,new OrganisationDataSnapshot(actual.people(),List.of(),actual.jobRoles()))).isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> validator.validate(proposal,refs,new OrganisationDataSnapshot(actual.people(),actual.teams(),List.of()))).isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> validator.validate(proposal,refs,new OrganisationDataSnapshot(List.of(),actual.teams(),actual.jobRoles()))).isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> validator.validate(proposal,refs,new OrganisationDataSnapshot(actual.people(),List.of(new OrganisationDataSnapshot.TeamSnapshot(team.getId(),"Existing","#ffffff")),actual.jobRoles()))).isInstanceOf(IllegalStateException.class);
	}
}
