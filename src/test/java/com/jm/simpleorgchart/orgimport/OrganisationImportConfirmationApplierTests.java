package com.jm.simpleorgchart.orgimport;

import com.jm.simpleorgchart.importworkflow.ConfirmationFingerprint;
import com.jm.simpleorgchart.importworkflow.StrongEtag;
import com.jm.simpleorgchart.importworkflow.ImportIdempotencyKey;
import com.jm.simpleorgchart.importworkflow.ImportProtocolException;
import com.jm.simpleorgchart.importworkflow.ImportProtocolFailure;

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
		var identity = database().get(6);
		var preview = preview(changingDocument());
		var result = applier.confirm(command(preview)).result();
		assertThat(result).isEqualTo(new OrganisationImportConfirmationResult(preview.id(),2,1,1,1,1,2,1,0,1));
		assertThat(position(required("report@example.com")).getManagerPositionId()).isEqualTo(required("lead@example.com").getPositionId());
		assertThat(position(required("lead@example.com")).getManagerPositionId()).isEqualTo(admin.getPositionId());
		assertThat(position(required("replace@example.com")).getManagerPositionId()).isEqualTo(required("report@example.com").getPositionId());
		assertThat(required("replace@example.com").getOnboardingState()).isEqualTo(UserOnboardingState.COMPLETE);
		assertThat(required("report@example.com").getOnboardingState()).isEqualTo(UserOnboardingState.PROFILE_PENDING);
		assertThat(teams.findById(team.getId()).orElseThrow().getColour()).isEqualTo("#445566");
		assertThat(snapshots.read().snapshot().people()).contains(before.people().stream().filter(p->p.id().equals(omitted.getId())).findFirst().orElseThrow());
		assertThat(database().get(6)).isEqualTo(identity);
		assertThat(receipts.count()).isEqualTo(1);
		assertThat(revision()).isEqualTo(1);
	}

	@Test void swapsOccupantsAtomicallyAndReplaysPositionCountsWithoutChangingPersonFields() {
		var first = replacement.getPositionId(); var second = omitted.getPositionId();
		var document = new OrganisationDocumentV1(1, List.of(), List.of(), List.of(
			new OrganisationDocumentV1.PositionEntry(first.toString(), role.getName(), team.getName(), admin.getPositionId().toString(), omitted.getEmail().value()),
			new OrganisationDocumentV1.PositionEntry(second.toString(), role.getName(), team.getName(), admin.getPositionId().toString(), replacement.getEmail().value())), List.of());
		var before = snapshots.read().snapshot().people();
		var command = command(preview(document));
		var result = applier.confirm(command).result();
		assertThat(result.updatedPeople()).isZero();
		assertThat(result.updatedPositions()).isEqualTo(2);
		assertThat(result.createdPositions()).isZero();
		assertThat(required("replace@example.com").getPositionId()).isEqualTo(second);
		assertThat(required("omitted@example.com").getPositionId()).isEqualTo(first);
		assertThat(snapshots.read().snapshot().people()).containsExactlyElementsOf(before);
		assertThat(applier.confirm(command).result()).isEqualTo(result);
		assertThat(revision()).isEqualTo(1);
	}

	@Test void suppliedVacancyUuidAndVacantManagerRoundTripWithoutFurtherRevision() {
		UUID manager = UUID.randomUUID(), report = UUID.randomUUID();
		var document = new OrganisationDocumentV1(1, List.of(), List.of(), List.of(
			new OrganisationDocumentV1.PositionEntry(report.toString(), role.getName(), null, manager.toString(), null),
			new OrganisationDocumentV1.PositionEntry(manager.toString(), role.getName(), null, admin.getPositionId().toString(), null)), List.of());
		var result = applier.confirm(command(preview(document))).result();
		assertThat(result.createdPositions()).isEqualTo(2);
		assertThat(result.vacantPositions()).isEqualTo(2);
		assertThat(positions.findById(report).orElseThrow().getManagerPositionId()).isEqualTo(manager);
		var export = new OrganisationExportDocumentFactory().create(snapshots.read().snapshot());
		var next = preview(export); var tag = etag(next);
		var noop = applier.confirm(new OrganisationImportConfirmationCommand(admin.getId(), new ImportIdempotencyKey(UUID.randomUUID()),
			ConfirmationFingerprint.from(next.id(), tag), tag, next)).result();
		assertThat(noop.createdPositions()).isZero(); assertThat(noop.updatedPositions()).isZero();
		assertThat(noop.vacantPositions()).isEqualTo(2); assertThat(noop.organisationRevision()).isEqualTo(1);
	}

	@Test void positionTriggerCorruptionIsReadFromPersistedValuesAndRollsBack() {
		var command = command(preview(changingDocument())); var before = database();
		jdbc.execute("CREATE FUNCTION corrupt_position() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN NEW.team_id := NULL; RETURN NEW; END $$");
		jdbc.execute("CREATE TRIGGER corrupt_position BEFORE INSERT OR UPDATE ON org_position FOR EACH ROW EXECUTE FUNCTION corrupt_position()");
		try {
			assertThatThrownBy(() -> applier.confirm(command)).isInstanceOf(IllegalStateException.class).hasMessage("Applied organisation import is invalid");
			assertThat(database()).isEqualTo(before);
		} finally { jdbc.execute("DROP TRIGGER corrupt_position ON org_position"); jdbc.execute("DROP FUNCTION corrupt_position()"); }
	}

	@Autowired jakarta.persistence.EntityManagerFactory entityManagerFactory;

	@Test void noOpConfirmationUsesBoundedQueriesIncludingFreshFinalValidation() {
		for (int index = 0; index < 35; index++) create("Person " + index, "person" + index + "@example.com", admin.getId(), Set.of(com.jm.simpleorgchart.user.UserRole.USER));
		var command = command(preview(new OrganisationExportDocumentFactory().create(snapshots.read().snapshot())));
		var statistics = entityManagerFactory.unwrap(org.hibernate.SessionFactory.class).getStatistics();
		statistics.setStatisticsEnabled(true); statistics.clear();
		try {
			assertThat(applier.confirm(command).result().organisationRevision()).isZero();
			assertThat(statistics.getPrepareStatementCount()).isLessThan(35);
		} finally { statistics.setStatisticsEnabled(false); }
	}

	@Test void provisionedPersonMayBecomeUnassignedWithoutChangingOnboarding() {
		var vacancy = positions.saveAndFlush(com.jm.simpleorgchart.position.Position.create(null, null, role));
		var person = com.jm.simpleorgchart.user.User.provision("Provisioned", com.jm.simpleorgchart.user.EmailAddress.of("provisioned@example.com"), Set.of(com.jm.simpleorgchart.user.UserRole.USER));
		person.assignPosition(vacancy.getId()); users.saveAndFlush(person);
		var document = new OrganisationDocumentV1(1, List.of(), List.of(), List.of(
			new OrganisationDocumentV1.PositionEntry(vacancy.getId().toString(), role.getName(), null, null, null)), List.of());
		var result = applier.confirm(command(preview(document))).result();
		assertThat(result.updatedPositions()).isEqualTo(1); assertThat(result.updatedPeople()).isZero();
		assertThat(required("provisioned@example.com").getPositionId()).isNull();
		assertThat(required("provisioned@example.com").getOnboardingState()).isEqualTo(UserOnboardingState.PROVISIONED);
	}

	@Test void coherentTamperingCannotApplyChangesAbsentFromReviewedDocument() {
		var original = preview(changingDocument()); var accepted = (OrganisationImportEvaluation.Accepted) original.evaluation(); var p = accepted.proposal();
		var old = p.updatedPositions().getFirst();
		var changed = new ProposedOrganisationPosition(old.id(), old.sourceIndex(), null, old.team(), old.jobRole(), old.occupant());
		var changedState = p.expectedState().positions().stream().map(position -> position.id().equals(old.id()) ? changed : position).toList();
		var forged = new OrganisationImportProposal(p.actorId(), p.baseline(), p.newTeams(), p.teamColourUpdates(), p.newJobRoles(), p.newPeople(), p.replacements(),
			p.skippedPeople(), p.unchangedPeople(), p.newPositions(), List.of(changed), p.unchangedPositions(),
			new OrganisationImportProposal.ExpectedState(p.expectedState().teams(), p.expectedState().jobRoles(), p.expectedState().people(), changedState));
		new OrganisationImportProposalIntegrityValidator().validate(forged);
		var tampered = new StoredOrganisationImportPreview(original.id(), original.actorId(), original.document(), original.existingEmailStrategy(), original.snapshot(),
			original.teamColourDecisions(), new OrganisationImportEvaluation.Accepted(forged, accepted.review()), false);
		var before = database();
		assertThatThrownBy(() -> applier.confirm(command(tampered))).isInstanceOf(IllegalStateException.class).hasMessage("Organisation import proposal is invalid");
		assertThat(database()).isEqualTo(before);
	}

	@Test void staleRevisionWrongEtagAndForgedFingerprintCannotWrite() {
		var preview = preview(changingDocument()); var before = database(); var command = command(preview);
		var wrong = StrongEtag.parse("\"wrong\"");
		assertThatThrownBy(() -> applier.confirm(new OrganisationImportConfirmationCommand(admin.getId(), key,
			ConfirmationFingerprint.from(preview.id(),wrong),wrong,preview)))
				.isInstanceOfSatisfying(ImportProtocolException.class,
						exception -> assertThat(exception.failure()).isEqualTo(ImportProtocolFailure.PRECONDITION_FAILED));
		assertThatThrownBy(() -> applier.confirm(new OrganisationImportConfirmationCommand(admin.getId(), key,
			ConfirmationFingerprint.from(UUID.randomUUID(),command.ifMatch()),command.ifMatch(),preview)))
				.isInstanceOfSatisfying(ImportProtocolException.class,
						exception -> assertThat(exception.failure()).isEqualTo(ImportProtocolFailure.PRECONDITION_FAILED));
		assertThat(database()).isEqualTo(before);
		jdbc.update("UPDATE application_setup SET organisation_revision=1"); before=database();
		assertThatThrownBy(() -> applier.confirm(command))
				.isInstanceOfSatisfying(ImportProtocolException.class,
						exception -> assertThat(exception.failure()).isEqualTo(ImportProtocolFailure.PRECONDITION_FAILED));
		assertThat(database()).isEqualTo(before);
	}

	@Test void corruptedProposalCannotChangeActorOrRemoveOmittedRecords() {
		var preview = preview(changingDocument());
		var accepted = (OrganisationImportEvaluation.Accepted)preview.evaluation(); var p=accepted.proposal();
		var broken = new OrganisationImportProposal(UUID.randomUUID(),p.baseline(),p.newTeams(),p.teamColourUpdates(),p.newJobRoles(),p.newPeople(),p.replacements(),p.skippedPeople(),p.unchangedPeople(), p.newPositions(), p.updatedPositions(), p.unchangedPositions(),p.expectedState());
		var corrupt = new StoredOrganisationImportPreview(preview.id(),preview.actorId(),preview.document(),preview.existingEmailStrategy(),preview.snapshot(),preview.teamColourDecisions(),new OrganisationImportEvaluation.Accepted(broken,accepted.review()),false);
		var before=database();
		assertThatThrownBy(() -> applier.confirm(command(corrupt))).isInstanceOf(RuntimeException.class);
		assertThat(database()).isEqualTo(before);
	}

	@ParameterizedTest
	@CsvSource({"team, INSERT", "job_role, INSERT", "team, UPDATE", "org_position, INSERT", "org_position, UPDATE", "app_user, INSERT", "app_user, UPDATE", "application_setup, UPDATE", "organisation_import_confirmation_receipt, INSERT"})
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
			return new ProposedOrganisationPerson(person.reference(),person.sourceIndex(),person.fullName(),person.email(),person.supplierName(),Set.of(com.jm.simpleorgchart.user.UserRole.USER),person.onboardingState());
		}).toList();
		var forged=new OrganisationImportProposal(p.actorId(),p.baseline(),p.newTeams(),p.teamColourUpdates(),p.newJobRoles(),p.newPeople(),p.replacements(),p.skippedPeople(),p.unchangedPeople(), p.newPositions(), p.updatedPositions(), p.unchangedPositions(),new OrganisationImportProposal.ExpectedState(p.expectedState().teams(),p.expectedState().jobRoles(),people, p.expectedState().positions()));
		var invalid=new StoredOrganisationImportPreview(original.id(),original.actorId(),original.document(),original.existingEmailStrategy(),original.snapshot(),original.teamColourDecisions(),new OrganisationImportEvaluation.Accepted(forged,accepted.review()),false);
		var before=database();
		assertThatThrownBy(() -> applier.confirm(command(invalid))).isInstanceOf(IllegalStateException.class).hasMessage("Organisation import proposal is invalid");
		assertThat(database()).isEqualTo(before);
	}

	@Test void independentAppliedValidatorChecksEntireCatalogueAndOmittedPeople() {
		var preview=preview(OrganisationImportFixtures.document(List.of(),List.of(),List.of()));
		var proposal=((OrganisationImportEvaluation.Accepted)preview.evaluation()).proposal(); var actual=preview.snapshot().snapshot();
		var validator=new AppliedOrganisationImportValidator();
		var refs=new AppliedOrganisationImportValidator.AppliedReferences(Map.of(),Map.of(),Map.of());
		validator.validate(proposal,refs,actual);
		assertThatThrownBy(() -> validator.validate(proposal,refs,OrganisationImportFixtures.snapshot(actual.people(),List.of(),actual.jobRoles()))).isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> validator.validate(proposal,refs,OrganisationImportFixtures.snapshot(actual.people(),actual.teams(),List.of()))).isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> validator.validate(proposal,refs,OrganisationImportFixtures.snapshot(List.of(),actual.teams(),actual.jobRoles()))).isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> validator.validate(proposal,refs,OrganisationImportFixtures.snapshot(actual.people(),List.of(new OrganisationDataSnapshot.TeamSnapshot(team.getId(),"Existing","#ffffff")),actual.jobRoles()))).isInstanceOf(IllegalStateException.class);
	}
}
