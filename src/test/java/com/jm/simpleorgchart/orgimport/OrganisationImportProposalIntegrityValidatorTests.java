package com.jm.simpleorgchart.orgimport;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static com.jm.simpleorgchart.orgimport.OrganisationImportEngineTests.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.UnaryOperator;

import org.junit.jupiter.api.Test;
import com.jm.simpleorgchart.user.UserRole;

class OrganisationImportProposalIntegrityValidatorTests {
	final OrganisationImportProposalIntegrityValidator validator = new OrganisationImportProposalIntegrityValidator();

	@Test void acceptsCompleteEngineProposal() {
		assertThatCode(() -> validator.validate(proposal())).doesNotThrowAnyException();
	}

	@Test void rejectsMissingEffectEvenWhenFullStateIsPlausible() {
		var p = proposal();
		reject(new OrganisationImportProposal(p.actorId(), p.baseline(), p.newTeams(), p.teamColourUpdates(), p.newJobRoles(),
				List.of(), p.replacements(), p.skippedPeople(), p.unchangedPeople(), p.newPositions(), p.updatedPositions(), p.unchangedPositions(), p.expectedState()));
	}

	@Test void rejectsDuplicateEffectCounts() {
		var p = proposal();
		reject(new OrganisationImportProposal(p.actorId(), p.baseline(), p.newTeams(), p.teamColourUpdates(), p.newJobRoles(),
				List.of(p.newPeople().getFirst(), p.newPeople().getFirst()), p.replacements(), p.skippedPeople(), p.unchangedPeople(), p.newPositions(), p.updatedPositions(), p.unchangedPositions(), p.expectedState()));
	}

	@Test void rejectsDuplicateIdsAndEmails() {
		var p = proposal();
		var people = new ArrayList<>(p.expectedState().people());
		people.add(people.getFirst());
		reject(withState(p, new OrganisationImportProposal.ExpectedState(p.expectedState().teams(), p.expectedState().jobRoles(), people, p.expectedState().positions())));
	}

	@Test void rejectsMalformedProposedKey() {
		reject(changeNewPerson(person -> new ProposedOrganisationPerson(new OrganisationImportReference.Proposed("secret-invalid-key"),
				person.sourceIndex(), person.fullName(), person.email(), person.supplierName(), person.roles(), person.onboardingState())));
	}

	@Test void rejectsDanglingExistingAndProposedCatalogueLinks() {
		reject(changePosition(p -> new ProposedOrganisationPosition(p.id(), p.sourceIndex(), p.managerPositionId(), new OrganisationImportReference.Existing(UUID.randomUUID()), p.jobRole(), p.occupant())));
		reject(changePosition(p -> new ProposedOrganisationPosition(p.id(), p.sourceIndex(), p.managerPositionId(), new OrganisationImportReference.Proposed("missing"), p.jobRole(), p.occupant())));
	}

	@Test void rejectsDanglingManagerAndSelfCycle() {
		reject(changePosition(p -> new ProposedOrganisationPosition(p.id(), p.sourceIndex(), UUID.randomUUID(), p.team(), p.jobRole(), p.occupant())));
		reject(changePosition(p -> new ProposedOrganisationPosition(p.id(), p.sourceIndex(), p.id(), p.team(), p.jobRole(), p.occupant())));
	}

	@Test void rejectsMissingRequiredRole() {
		reject(changePosition(p -> new ProposedOrganisationPosition(p.id(), p.sourceIndex(), p.managerPositionId(), p.team(), null, p.occupant())));
	}

	@Test void rejectsFullNameWhosePreservedWhitespaceExceedsStorageLimit() {
		reject(changeNewPerson(person -> new ProposedOrganisationPerson(person.reference(), person.sourceIndex(), " " + "a".repeat(200), person.email(), person.supplierName(), person.roles(), person.onboardingState())));
	}

	@Test void acceptsFullNameAtStorageLimitIncludingPreservedWhitespace() {
		var proposal = changeNewPerson(person -> new ProposedOrganisationPerson(person.reference(), person.sourceIndex(), " " + "a".repeat(199), person.email(), person.supplierName(), person.roles(), person.onboardingState()));
		assertThatCode(() -> validator.validate(proposal)).doesNotThrowAnyException();
	}

	@Test void rejectsOmittedTargetDeletion() {
		var p = proposal();
		reject(withState(p, new OrganisationImportProposal.ExpectedState(p.expectedState().teams(), p.expectedState().jobRoles(), p.newPeople(), p.expectedState().positions())));
	}

	@Test void rejectsMissingAndDuplicateCatalogueState() {
		var p = proposal();
		reject(withState(p, new OrganisationImportProposal.ExpectedState(List.of(), p.expectedState().jobRoles(), p.expectedState().people(), p.expectedState().positions())));
		reject(withState(p, new OrganisationImportProposal.ExpectedState(List.of(p.expectedState().teams().getFirst(), p.expectedState().teams().getFirst()),
				p.expectedState().jobRoles(), p.expectedState().people(), p.expectedState().positions())));
	}

	@Test void rejectsTamperedRetainedValues() {
		var p = proposal();
		var people = new ArrayList<>(p.expectedState().people());
		var old = people.getFirst();
		people.set(0, new ProposedOrganisationPerson(old.reference(), old.sourceIndex(), "Changed secret", old.email(), old.supplierName(), old.roles(), old.onboardingState()));
		reject(withState(p, new OrganisationImportProposal.ExpectedState(p.expectedState().teams(), p.expectedState().jobRoles(), people, p.expectedState().positions())));
	}

	@Test void rejectsActorDemotionEvenWithAnotherAdministrator() {
		var p = accepted(new OrganisationImportEngine().evaluate(OTHER, document(person("Admin", "admin@example.com", false),
				person("New", "new@example.com", true)), OrganisationExistingEmailStrategy.REPLACE, Map.of(), snapshot()));
		reject(new OrganisationImportProposal(ACTOR, p.baseline(), p.newTeams(), p.teamColourUpdates(), p.newJobRoles(), p.newPeople(), p.replacements(), p.skippedPeople(), p.unchangedPeople(), p.newPositions(), p.updatedPositions(), p.unchangedPositions(), p.expectedState()));
	}

	@Test void permitsPreservingProvisionedPeopleWhenSkippedOrOmitted() {
		var base = snapshot().snapshot();
		var provisioned = new OrganisationDataSnapshot.PersonSnapshot(OTHER, "Other", com.jm.simpleorgchart.user.EmailAddress.of("other@example.com"), null, Set.of(UserRole.USER), com.jm.simpleorgchart.user.UserOnboardingState.PROVISIONED);
		var snapshot = new RevisionedOrganisationDataSnapshot(7, OrganisationImportFixtures.snapshot(
				List.of(base.people().getFirst(), provisioned), base.teams(), base.jobRoles()));
		var omitted = accepted(new OrganisationImportEngine().evaluate(ACTOR, document(), OrganisationExistingEmailStrategy.ERROR, Map.of(), snapshot));
		var skipped = accepted(new OrganisationImportEngine().evaluate(ACTOR, document(person("Ignored", "other@example.com", false)),
				OrganisationExistingEmailStrategy.SKIP, Map.of(), snapshot));
		assertThatCode(() -> validator.validate(omitted)).doesNotThrowAnyException();
		assertThatCode(() -> validator.validate(skipped)).doesNotThrowAnyException();
	}

	private OrganisationImportProposal changeNewPerson(UnaryOperator<ProposedOrganisationPerson> change) {
		var p = proposal();
		var replacement = change.apply(p.newPeople().getFirst());
		var people = new ArrayList<>(p.expectedState().people());
		people.set(people.size() - 1, replacement);
		return new OrganisationImportProposal(p.actorId(), p.baseline(), p.newTeams(), p.teamColourUpdates(), p.newJobRoles(), List.of(replacement),
				p.replacements(), p.skippedPeople(), p.unchangedPeople(), p.newPositions(), p.updatedPositions(), p.unchangedPositions(), new OrganisationImportProposal.ExpectedState(p.expectedState().teams(), p.expectedState().jobRoles(), people, p.expectedState().positions()));
	}
	private OrganisationImportProposal changePosition(UnaryOperator<ProposedOrganisationPosition> change) {
		var p = proposal();
		var replacement = change.apply(p.newPositions().getFirst());
		var positions = new ArrayList<>(p.expectedState().positions()); positions.set(positions.size() - 1, replacement);
		return new OrganisationImportProposal(p.actorId(), p.baseline(), p.newTeams(), p.teamColourUpdates(), p.newJobRoles(), p.newPeople(), p.replacements(),
			p.skippedPeople(), p.unchangedPeople(), List.of(replacement), p.updatedPositions(), p.unchangedPositions(),
			new OrganisationImportProposal.ExpectedState(p.expectedState().teams(), p.expectedState().jobRoles(), p.expectedState().people(), positions));
	}
	private static OrganisationImportProposal withState(OrganisationImportProposal p, OrganisationImportProposal.ExpectedState state) {
		return new OrganisationImportProposal(p.actorId(), p.baseline(), p.newTeams(), p.teamColourUpdates(), p.newJobRoles(), p.newPeople(), p.replacements(), p.skippedPeople(), p.unchangedPeople(), p.newPositions(), p.updatedPositions(), p.unchangedPositions(), state);
	}
	private static OrganisationImportProposal proposal() {
		return accepted(new OrganisationImportEngine().evaluate(ACTOR, document(person("New", "new@example.com", false)), OrganisationExistingEmailStrategy.ERROR, Map.of(), snapshot()));
	}
	private void reject(OrganisationImportProposal p) {
		assertThatThrownBy(() -> validator.validate(p)).isInstanceOf(IllegalStateException.class)
				.hasMessage("Organisation import proposal is invalid").hasNoCause();
	}
}
