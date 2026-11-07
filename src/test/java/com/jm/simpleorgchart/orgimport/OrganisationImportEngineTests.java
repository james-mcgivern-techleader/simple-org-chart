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

	@Test void createsPeopleAndResolvesForwardImportedAndExistingManagers() {
		var document = document(person("Worker", "worker@example.com", "lead@example.com", false),
				person("Lead", "lead@example.com", " ADMIN@example.com ", false));
		var result = accepted(engine.evaluate(ACTOR, document, OrganisationExistingEmailStrategy.ERROR, Map.of(), snapshot()));
		assertThat(result.newPeople()).hasSize(2);
		assertThat(result.newPeople().get(0).manager()).isEqualTo(new OrganisationImportReference.Proposed("lead@example.com"));
		assertThat(result.newPeople().get(1).manager()).isEqualTo(new OrganisationImportReference.Existing(ACTOR));
		assertThat(result.newPeople().get(0).onboardingState()).isEqualTo(UserOnboardingState.PROFILE_PENDING);
		assertThat(result.expectedState().people()).hasSize(4);
		assertThat(result.baseline()).isEqualTo(snapshot());
	}

	@Test void rejectsExistingEmailUnderError() {
		assertCodes(engine.evaluate(ACTOR, document(person("Changed", "OTHER@example.com", null, false)),
				OrganisationExistingEmailStrategy.ERROR, Map.of(), snapshot()), OrganisationImportIssueCode.EMAIL_ALREADY_EXISTS);
	}

	@Test void skipPreservesExistingValuesAndCanBeReferencedAsManager() {
		var proposal = accepted(engine.evaluate(ACTOR, document(person("Changed", "other@example.com", "missing@example.com", true),
				person("New", "new@example.com", "other@example.com", false)), OrganisationExistingEmailStrategy.SKIP, Map.of(), snapshot()));
		assertThat(proposal.skippedPeople()).hasSize(1);
		assertThat(proposal.skippedPeople().getFirst().fullName()).isEqualTo("Other");
		assertThat(proposal.skippedPeople().getFirst().roles()).containsExactly(USER);
		assertThat(proposal.newPeople().getFirst().manager()).isEqualTo(new OrganisationImportReference.Existing(OTHER));
		assertThat(proposal.replacements()).isEmpty();
	}

	@Test void replaceClearsExplicitNullsAndRetainsIdentityAndOnboarding() {
		var proposal = accepted(engine.evaluate(ACTOR, document(person(" Changed ", "OTHER@example.com", null, true)),
				OrganisationExistingEmailStrategy.REPLACE, Map.of(), snapshot()));
		var replacement = proposal.replacements().getFirst();
		assertThat(replacement.reference()).isEqualTo(new OrganisationImportReference.Existing(OTHER));
		assertThat(replacement.fullName()).isEqualTo(" Changed ");
		assertThat(replacement.team()).isNull();
		assertThat(replacement.manager()).isNull();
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
		var namedPerson = new OrganisationDataSnapshot.PersonSnapshot(OTHER, " Ada ", EmailAddress.of("other@example.com"),
				ACTOR, TEAM, ROLE, "Supplier", Set.of(USER), UserOnboardingState.COMPLETE);
		var baseline = new RevisionedOrganisationDataSnapshot(7, new OrganisationDataSnapshot(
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
		assertCodes(engine.evaluate(ACTOR, document(person(" " + "a".repeat(200), "new@example.com", null, false)),
				OrganisationExistingEmailStrategy.ERROR, Map.of(), snapshot()), OrganisationImportIssueCode.VALUE_TOO_LONG);
	}

	@Test void rejectsMissingManager() {
		assertCodes(engine.evaluate(ACTOR, document(person("New", "new@example.com", "missing@example.com", false)),
				OrganisationExistingEmailStrategy.ERROR, Map.of(), snapshot()), OrganisationImportIssueCode.MANAGER_NOT_FOUND);
	}

	@Test void rejectsSelfManager() {
		assertCodes(engine.evaluate(ACTOR, document(person("New", "new@example.com", "new@example.com", false)),
				OrganisationExistingEmailStrategy.ERROR, Map.of(), snapshot()), OrganisationImportIssueCode.SELF_MANAGER);
	}

	@Test void rejectsCycleThroughOmittedPerson() {
		assertCodes(engine.evaluate(ACTOR, document(person("Admin", "admin@example.com", "other@example.com", true)),
				OrganisationExistingEmailStrategy.REPLACE, Map.of(), snapshot()), OrganisationImportIssueCode.REPORTING_CYCLE);
	}

	@Test void rejectsSelfDemotionEvenWhenDocumentAddsAnAdministrator() {
		assertCodes(engine.evaluate(ACTOR, document(person("Admin", "admin@example.com", null, false),
				person("New admin", "new@example.com", null, true)), OrganisationExistingEmailStrategy.REPLACE, Map.of(), snapshot()),
				OrganisationImportIssueCode.SELF_ADMIN_CHANGE_NOT_ALLOWED);
	}

	@Test void rejectsFinalAdministratorRemoval() {
		assertCodes(engine.evaluate(OTHER, document(person("Admin", "admin@example.com", null, false)),
				OrganisationExistingEmailStrategy.REPLACE, Map.of(), snapshot()), OrganisationImportIssueCode.ADMINISTRATOR_REQUIRED);
	}

	@Test void newAdministratorSatisfiesRetentionInvariant() {
		var proposal = accepted(engine.evaluate(OTHER, document(person("Admin", "admin@example.com", null, false),
				person("New admin", "new@example.com", null, true)), OrganisationExistingEmailStrategy.REPLACE, Map.of(), snapshot()));
		assertThat(proposal.newPeople().getFirst().roles()).contains(ADMIN);
	}

	@Test void consumesCataloguePlanAndRefusesStaleColourDecisions() {
		var doc = new OrganisationDocumentV1(1, List.of(new OrganisationDocumentV1.TeamEntry("Existing", "#abcdef"),
				new OrganisationDocumentV1.TeamEntry("New team", "#123456")), List.of(new OrganisationDocumentV1.JobRoleEntry("New role")),
				List.of(new OrganisationDocumentV1.PersonEntry("New", "new@example.com", "new ROLE", "NEW TEAM", null, null, false)));
		var decision = new TeamColourDecision("Existing", "#000000", "#abcdef", TeamColourResolution.USE_IMPORTED);
		var proposal = accepted(engine.evaluate(ACTOR, doc, OrganisationExistingEmailStrategy.ERROR, Map.of("existing", decision), snapshot()));
		assertThat(proposal.newTeams()).hasSize(1);
		assertThat(proposal.newJobRoles()).hasSize(1);
		assertThat(proposal.teamColourUpdates()).hasSize(1);
		assertThat(proposal.newPeople().getFirst().team()).isEqualTo(new OrganisationImportReference.Proposed("new team"));
		assertCodes(engine.evaluate(ACTOR, doc, OrganisationExistingEmailStrategy.ERROR, Map.of("existing",
				new TeamColourDecision("Existing", "#ffffff", "#abcdef", TeamColourResolution.USE_IMPORTED)), snapshot()),
				OrganisationImportIssueCode.TEAM_COLOUR_RESOLUTION_REQUIRED);
	}

	@Test void rejectsDanglingManagerOnRetainedPerson() {
		var broken = new OrganisationDataSnapshot.PersonSnapshot(OTHER, "Other", EmailAddress.of("other@example.com"),
				UUID.fromString("00000000-0000-0000-0000-000000000099"), null, ROLE, null, Set.of(USER), UserOnboardingState.COMPLETE);
		var snapshot = new RevisionedOrganisationDataSnapshot(7, new OrganisationDataSnapshot(
				List.of(snapshot().snapshot().people().getFirst(), broken), snapshot().snapshot().teams(), snapshot().snapshot().jobRoles()));
		assertCodes(engine.evaluate(ACTOR, document(), OrganisationExistingEmailStrategy.ERROR, Map.of(), snapshot),
				OrganisationImportIssueCode.MANAGER_NOT_FOUND);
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
		return new OrganisationDocumentV1(1, List.of(), List.of(), List.of(people));
	}
	static OrganisationDocumentV1.PersonEntry person(String name, String email, String manager, boolean admin) {
		return new OrganisationDocumentV1.PersonEntry(name, email, "Engineer", null, manager, null, admin);
	}
	static RevisionedOrganisationDataSnapshot snapshot() {
		return new RevisionedOrganisationDataSnapshot(7, new OrganisationDataSnapshot(List.of(
				new OrganisationDataSnapshot.PersonSnapshot(ACTOR, "Admin", EmailAddress.of("admin@example.com"), null, null, ROLE, null, Set.of(USER, ADMIN), UserOnboardingState.COMPLETE),
				new OrganisationDataSnapshot.PersonSnapshot(OTHER, "Other", EmailAddress.of("other@example.com"), ACTOR, TEAM, ROLE, "Supplier", Set.of(USER), UserOnboardingState.COMPLETE)),
				List.of(new OrganisationDataSnapshot.TeamSnapshot(TEAM, "Existing", "#000000")),
				List.of(new OrganisationDataSnapshot.JobRoleSnapshot(ROLE, "Engineer"))));
	}
}
