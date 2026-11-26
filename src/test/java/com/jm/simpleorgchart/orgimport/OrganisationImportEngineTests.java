package com.jm.simpleorgchart.orgimport;

import static org.assertj.core.api.Assertions.assertThat;
import static com.jm.simpleorgchart.user.UserRole.*;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.UserOnboardingState;

class OrganisationImportEngineTests {
	static final UUID ACTOR = UUID.fromString("00000000-0000-0000-0000-000000000001");
	static final UUID OTHER = UUID.fromString("00000000-0000-0000-0000-000000000002");
	static final UUID ROLE = UUID.fromString("00000000-0000-0000-0000-000000000003");
	static final UUID TEAM = UUID.fromString("00000000-0000-0000-0000-000000000004");
	final OrganisationImportEngine engine = new OrganisationImportEngine();

	@Test void createsPeopleAndOccupiedPositionsWithPendingOnboarding() {
		var document = document(person("Worker", "worker@example.com", false),
				person("Lead", "lead@example.com", false));
		var result = accepted(engine.evaluate(ACTOR, document, OrganisationExistingEmailStrategy.ERROR, Map.of(), snapshot()));
		assertThat(result.newPeople()).hasSize(2);
		assertThat(result.newPeople().get(0).onboardingState()).isEqualTo(UserOnboardingState.PROFILE_PENDING);
		assertThat(result.expectedState().people()).hasSize(4);
		assertThat(result.baseline()).isEqualTo(snapshot());
	}

	@Test void rejectsExistingEmailUnderError() {
		assertCodes(engine.evaluate(ACTOR, document(person("Changed", "OTHER@example.com", false)),
				OrganisationExistingEmailStrategy.ERROR, Map.of(), snapshot()), OrganisationImportIssueCode.EMAIL_ALREADY_EXISTS);
	}

	@Test void skipPreservesExistingPersonValuesWhileCreatingOtherPeople() {
		var proposal = accepted(engine.evaluate(ACTOR, document(person("Changed", "other@example.com", true),
				person("New", "new@example.com", false)), OrganisationExistingEmailStrategy.SKIP, Map.of(), snapshot()));
		assertThat(proposal.skippedPeople()).hasSize(1);
		assertThat(proposal.skippedPeople().getFirst().fullName()).isEqualTo("Other");
		assertThat(proposal.skippedPeople().getFirst().roles()).containsExactly(USER);
		assertThat(proposal.replacements()).isEmpty();
	}

	@Test void replaceClearsExplicitNullsAndRetainsIdentityAndOnboarding() {
		var proposal = accepted(engine.evaluate(ACTOR, document(person(" Changed ", "OTHER@example.com", true)),
				OrganisationExistingEmailStrategy.REPLACE, Map.of(), snapshot()));
		var replacement = proposal.replacements().getFirst();
		assertThat(replacement.reference()).isEqualTo(new OrganisationImportReference.Existing(OTHER));
		assertThat(replacement.fullName()).isEqualTo(" Changed ");
		assertThat(replacement.supplierName()).isNull();
		assertThat(replacement.roles()).containsExactlyInAnyOrder(USER, ADMIN);
		assertThat(replacement.onboardingState()).isEqualTo(UserOnboardingState.COMPLETE);
	}

	@Test void unchangedExportHasNoEffectiveWritesAndPreservesOmittedCatalogues() {
		var export = new OrganisationExportDocumentFactory().create(snapshot().snapshot());
		var proposal = accepted(engine.evaluate(ACTOR, export, OrganisationExistingEmailStrategy.REPLACE, Map.of(), snapshot()));
		assertThat(proposal.replacements()).isEmpty();
		assertThat(proposal.unchangedPeople()).hasSize(2);
		assertThat(proposal.newPeople()).isEmpty();
		assertThat(proposal.newTeams()).isEmpty();
		assertThat(proposal.teamColourUpdates()).isEmpty();
		assertThat(proposal.expectedState().teams()).hasSize(1);
	}

	@Test void unchangedExportPreservesFullNameWhitespaceWithoutReplacement() {
		var original = snapshot().snapshot();
		var namedPerson = new OrganisationDataSnapshot.PersonSnapshot(OTHER, " Ada ", EmailAddress.of("other@example.com"), "Supplier", Set.of(USER), UserOnboardingState.COMPLETE);
		var baseline = new RevisionedOrganisationDataSnapshot(7, OrganisationImportFixtures.snapshot(
				List.of(original.people().getFirst(), namedPerson), original.teams(), original.jobRoles()));
		var export = new OrganisationExportDocumentFactory().create(baseline.snapshot());

		var evaluation = engine.evaluate(ACTOR, export, OrganisationExistingEmailStrategy.REPLACE, Map.of(), baseline);
		var proposal = accepted(evaluation);

		assertThat(proposal.replacements()).isEmpty();
		assertThat(proposal.unchangedPeople()).filteredOn(person -> person.email().equals(namedPerson.email()))
				.singleElement().extracting(ProposedOrganisationPerson::fullName).isEqualTo(" Ada ");
		assertThat(evaluation.review().people()).filteredOn(row -> row.values().email().equals("other@example.com"))
				.singleElement().satisfies(row -> {
					assertThat(row.action()).isEqualTo(OrganisationPersonAction.NO_CHANGES);
					assertThat(row.values().fullName()).isEqualTo(" Ada ");
					assertThat(row.overwriteFields()).isEmpty();
				});
	}

	@Test void rejectsFullNameWhosePreservedWhitespaceExceedsStorageLimit() {
		assertCodes(engine.evaluate(ACTOR, document(person(" " + "a".repeat(200), "new@example.com", false)),
				OrganisationExistingEmailStrategy.ERROR, Map.of(), snapshot()), OrganisationImportIssueCode.VALUE_TOO_LONG);
	}

	@Test void rejectsMissingManager() {
		assertCodes(engine.evaluate(ACTOR, positions(new OrganisationDocumentV1.PositionEntry(UUID.randomUUID().toString(), "Engineer", null, UUID.randomUUID().toString(), null)), OrganisationExistingEmailStrategy.ERROR, Map.of(), snapshot()), OrganisationImportIssueCode.MANAGER_NOT_FOUND);
	}

	@Test void rejectsSelfManager() {
		String id = UUID.randomUUID().toString();
		assertCodes(engine.evaluate(ACTOR, positions(new OrganisationDocumentV1.PositionEntry(id, "Engineer", null, id, null)), OrganisationExistingEmailStrategy.ERROR, Map.of(), snapshot()), OrganisationImportIssueCode.SELF_MANAGER);
	}

	@Test void rejectsCycleThroughOmittedPosition() {
		var base = OrganisationPositionImportTests.baseline();
		assertCodes(engine.evaluate(OrganisationPositionImportTests.ACTOR, OrganisationPositionImportTests.document(
			OrganisationPositionImportTests.position(OrganisationPositionImportTests.ROOT, OrganisationPositionImportTests.CHILD, "admin@example.com")), OrganisationExistingEmailStrategy.REPLACE, Map.of(), base), OrganisationImportIssueCode.REPORTING_CYCLE);
	}

	@Test void rejectsSelfDemotionEvenWhenDocumentAddsAnAdministrator() {
		assertCodes(engine.evaluate(ACTOR, document(person("Admin", "admin@example.com", false),
				person("New admin", "new@example.com", true)), OrganisationExistingEmailStrategy.REPLACE, Map.of(), snapshot()),
				OrganisationImportIssueCode.SELF_ADMIN_CHANGE_NOT_ALLOWED);
	}

	@Test void rejectsFinalAdministratorRemoval() {
		assertCodes(engine.evaluate(OTHER, document(person("Admin", "admin@example.com", false)),
				OrganisationExistingEmailStrategy.REPLACE, Map.of(), snapshot()), OrganisationImportIssueCode.ADMINISTRATOR_REQUIRED);
	}

	@Test void newAdministratorSatisfiesRetentionInvariant() {
		var proposal = accepted(engine.evaluate(OTHER, document(person("Admin", "admin@example.com", false),
				person("New admin", "new@example.com", true)), OrganisationExistingEmailStrategy.REPLACE, Map.of(), snapshot()));
		assertThat(proposal.newPeople().getFirst().roles()).contains(ADMIN);
	}

	@Test void consumesCataloguePlanAndRefusesStaleColourDecisions() {
		var doc = OrganisationImportFixtures.document( List.of(new OrganisationDocumentV1.TeamEntry("Existing", "#abcdef"),
				new OrganisationDocumentV1.TeamEntry("New team", "#123456")), List.of(new OrganisationDocumentV1.JobRoleEntry("New role")),
				List.of(new OrganisationDocumentV1.PersonEntry("New", "new@example.com", null, false)));
		var decision = new TeamColourDecision("Existing", "#000000", "#abcdef", TeamColourResolution.USE_IMPORTED);
		var proposal = accepted(engine.evaluate(ACTOR, doc, OrganisationExistingEmailStrategy.ERROR, Map.of("existing", decision), snapshot()));
		assertThat(proposal.newTeams()).hasSize(1);
		assertThat(proposal.newJobRoles()).hasSize(1);
		assertThat(proposal.teamColourUpdates()).hasSize(1);
		assertCodes(engine.evaluate(ACTOR, doc, OrganisationExistingEmailStrategy.ERROR, Map.of("existing",
				new TeamColourDecision("Existing", "#ffffff", "#abcdef", TeamColourResolution.USE_IMPORTED)), snapshot()),
				OrganisationImportIssueCode.TEAM_COLOUR_RESOLUTION_REQUIRED);
	}

	@Test void rejectsDanglingManagerOnRetainedPosition() {
		var base = snapshot().snapshot();
		var broken = new OrganisationDataSnapshot.PositionSnapshot(UUID.randomUUID(), ROLE, null, UUID.randomUUID(), null);
		var positions = new java.util.ArrayList<>(base.positions()); positions.add(broken);
		var snapshot = new RevisionedOrganisationDataSnapshot(7, new OrganisationDataSnapshot(base.people(), positions, base.teams(), base.jobRoles()));
		assertCodes(engine.evaluate(ACTOR, document(), OrganisationExistingEmailStrategy.ERROR, Map.of(), snapshot), OrganisationImportIssueCode.MANAGER_NOT_FOUND);
	}

	static OrganisationDocumentV1 positions(OrganisationDocumentV1.PositionEntry... positions) {
		return new OrganisationDocumentV1(1, List.of(), List.of(), List.of(positions), List.of());
	}
	static OrganisationImportProposal accepted(OrganisationImportEvaluation evaluation) {
		assertThat(evaluation).isInstanceOf(OrganisationImportEvaluation.Accepted.class);
		return ((OrganisationImportEvaluation.Accepted) evaluation).proposal();
	}
	static void assertCodes(OrganisationImportEvaluation evaluation, OrganisationImportIssueCode... codes) {
		assertThat(evaluation).isInstanceOf(OrganisationImportEvaluation.Rejected.class);
		assertThat(((OrganisationImportEvaluation.Rejected) evaluation).issues()).extracting(OrganisationImportIssue::code).contains(codes);
	}
	static OrganisationDocumentV1 document(OrganisationDocumentV1.PersonEntry... people) {
		return OrganisationImportFixtures.document( List.of(), List.of(), List.of(people));
	}
	static OrganisationDocumentV1.PersonEntry person(String name, String email, boolean admin) {
		return new OrganisationDocumentV1.PersonEntry(name, email, null, admin);
	}
	static RevisionedOrganisationDataSnapshot snapshot() {
		return new RevisionedOrganisationDataSnapshot(7, OrganisationImportFixtures.snapshot(List.of(
				new OrganisationDataSnapshot.PersonSnapshot(ACTOR, "Admin", EmailAddress.of("admin@example.com"), null, Set.of(USER, ADMIN), UserOnboardingState.COMPLETE),
				new OrganisationDataSnapshot.PersonSnapshot(OTHER, "Other", EmailAddress.of("other@example.com"), "Supplier", Set.of(USER), UserOnboardingState.COMPLETE)),
				List.of(new OrganisationDataSnapshot.TeamSnapshot(TEAM, "Existing", "#000000")),
				List.of(new OrganisationDataSnapshot.JobRoleSnapshot(ROLE, "Engineer"))));
	}
}
