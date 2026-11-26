package com.jm.simpleorgchart.orgimport;

import static com.jm.simpleorgchart.orgimport.OrganisationDocumentValidator.normalizedKey;
import static com.jm.simpleorgchart.orgimport.ProposedOrganisationPerson.existing;
import static com.jm.simpleorgchart.user.UserRole.ADMIN;
import static com.jm.simpleorgchart.user.UserRole.USER;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;

import com.jm.simpleorgchart.user.SupplierNames;
import com.jm.simpleorgchart.user.UserOnboardingState;

/** Independently replays declared effects against the captured baseline; never invokes the engine. */
public final class OrganisationImportProposalIntegrityValidator {

	public void validate(OrganisationImportProposal proposal) {
		try {
			check(proposal != null);
			var state = proposal.expectedState();
			var teams = index(state.teams(), OrganisationImportProposal.TeamState::reference);
			var roles = index(state.jobRoles(), OrganisationImportProposal.JobRoleState::reference);
			var people = index(state.people(), ProposedOrganisationPerson::reference);
			validateCatalogueValues(state);
			validateCatalogueEffects(proposal, teams, roles);
			validatePeopleEffects(proposal, people);
			validatePeopleValues(people);
			validateAdministrators(proposal, people);
			validatePositions(proposal, people, teams.keySet(), roles.keySet());
		} catch (RuntimeException exception) {
			// Deliberately suppress causes: a corrupted internal proposal must never leak its values.
			throw new IllegalStateException("Organisation import proposal is invalid");
		}
	}

	private static void validateCatalogueValues(OrganisationImportProposal.ExpectedState state) {
		Set<String> teamNames = new HashSet<>();
		for (var team : state.teams()) {
			check(validName(team.name()) && teamNames.add(normalizedKey(team.name())));
			check(team.colour() != null && team.colour().matches("#[0-9a-fA-F]{6}"));
			validateProposedKey(team.reference(), normalizedKey(team.name()));
		}
		Set<String> roleNames = new HashSet<>();
		for (var role : state.jobRoles()) {
			check(validName(role.name()) && roleNames.add(normalizedKey(role.name())));
			validateProposedKey(role.reference(), normalizedKey(role.name()));
		}
	}

	private static void validateCatalogueEffects(OrganisationImportProposal proposal,
			Map<OrganisationImportReference, OrganisationImportProposal.TeamState> teams,
			Map<OrganisationImportReference, OrganisationImportProposal.JobRoleState> roles) {
		Map<OrganisationImportReference, OrganisationImportProposal.TeamState> expectedTeams = new HashMap<>();
		proposal.baseline().snapshot().teams().forEach(team -> expectedTeams.put(existing(team.id()),
				new OrganisationImportProposal.TeamState(existing(team.id()), team.name(), team.colour())));
		Set<Integer> teamSources = new HashSet<>();
		Set<OrganisationImportReference> updated = new HashSet<>();
		for (var team : proposal.newTeams()) {
			check(team.reference() instanceof OrganisationImportReference.Proposed && teamSources.add(team.sourceIndex()));
			check(expectedTeams.putIfAbsent(team.reference(), new OrganisationImportProposal.TeamState(team.reference(), team.name(), team.colour())) == null);
		}
		for (var team : proposal.teamColourUpdates()) {
			check(team.reference() instanceof OrganisationImportReference.Existing && teamSources.add(team.sourceIndex()) && updated.add(team.reference()));
			var before = expectedTeams.get(team.reference());
			check(before != null && before.name().equals(team.name()) && !before.colour().equalsIgnoreCase(team.colour()));
			expectedTeams.put(team.reference(), new OrganisationImportProposal.TeamState(team.reference(), team.name(), team.colour()));
		}
		check(expectedTeams.equals(teams));
		Map<OrganisationImportReference, OrganisationImportProposal.JobRoleState> expectedRoles = new HashMap<>();
		proposal.baseline().snapshot().jobRoles().forEach(role -> expectedRoles.put(existing(role.id()),
				new OrganisationImportProposal.JobRoleState(existing(role.id()), role.name())));
		Set<Integer> roleSources = new HashSet<>();
		for (var role : proposal.newJobRoles()) {
			check(role.reference() instanceof OrganisationImportReference.Proposed && roleSources.add(role.sourceIndex()));
			check(expectedRoles.putIfAbsent(role.reference(), new OrganisationImportProposal.JobRoleState(role.reference(), role.name())) == null);
		}
		check(expectedRoles.equals(roles));
	}

	private static void validatePeopleEffects(OrganisationImportProposal proposal,
			Map<OrganisationImportReference, ProposedOrganisationPerson> people) {
		Map<OrganisationImportReference, ProposedOrganisationPerson> expected = new HashMap<>();
		Map<OrganisationImportReference, OrganisationDataSnapshot.PersonSnapshot> baseline = new HashMap<>();
		proposal.baseline().snapshot().people().forEach(person -> {
			baseline.put(existing(person.id()), person);
			expected.put(existing(person.id()), ProposedOrganisationPerson.retained(person, null));
		});
		Set<Integer> sources = new HashSet<>();
		Set<OrganisationImportReference> effects = new HashSet<>();
		for (var person : proposal.newPeople()) {
			validateSource(person, sources, effects);
			check(person.reference() instanceof OrganisationImportReference.Proposed);
			check(person.onboardingState() == UserOnboardingState.PROFILE_PENDING);
			check(expected.putIfAbsent(person.reference(), person) == null);
		}
		for (var person : proposal.replacements()) {
			validateSource(person, sources, effects);
			var before = baseline.get(person.reference());
			check(before != null && before.email().equals(person.email()) && before.onboardingState() == person.onboardingState());
			check(!ProposedOrganisationPerson.retained(before, person.sourceIndex()).equals(person));
			expected.put(person.reference(), person);
		}
		for (var retained : List.of(proposal.skippedPeople(), proposal.unchangedPeople())) {
			for (var person : retained) {
				validateSource(person, sources, effects);
				var before = baseline.get(person.reference());
				check(before != null && ProposedOrganisationPerson.retained(before, person.sourceIndex()).equals(person));
				expected.put(person.reference(), person);
			}
		}
		for (int source = 0; source < sources.size(); source++) check(sources.contains(source));
		check(expected.equals(people));
	}

	private static void validatePeopleValues(Map<OrganisationImportReference, ProposedOrganisationPerson> people) {
		Set<String> emails = new HashSet<>();
		for (var person : people.values()) {
			check(validFullName(person.fullName()) && person.email() != null && emails.add(person.email().value()));
			validateProposedKey(person.reference(), person.email().value());
			check(person.roles().contains(USER) && person.onboardingState() != null);
			check(Objects.equals(person.supplierName(), SupplierNames.normalize(person.supplierName())));
		}
	}

	private static void validateAdministrators(OrganisationImportProposal proposal,
			Map<OrganisationImportReference, ProposedOrganisationPerson> people) {
		check(people.values().stream().anyMatch(person -> person.roles().contains(ADMIN)));
		var actorBefore = proposal.baseline().snapshot().people().stream()
				.filter(person -> person.id().equals(proposal.actorId())).findFirst().orElseThrow();
		check(!actorBefore.roles().contains(ADMIN) || people.get(existing(proposal.actorId())).roles().contains(ADMIN));
	}

	private static void validatePositions(OrganisationImportProposal proposal, Map<OrganisationImportReference, ProposedOrganisationPerson> people,
			Set<OrganisationImportReference> teams, Set<OrganisationImportReference> roles) {
		Map<java.util.UUID, ProposedOrganisationPosition> expected = new HashMap<>();
		proposal.baseline().snapshot().positions().forEach(p -> expected.put(p.id(), ProposedOrganisationPosition.retained(p, null)));
		Set<Integer> sources = new HashSet<>();
		Set<java.util.UUID> effects = new HashSet<>();
		for (var list : List.of(proposal.newPositions(), proposal.updatedPositions(), proposal.unchangedPositions())) {
			for (var position : list) {
				check(position.id() != null && position.sourceIndex() != null && position.sourceIndex() >= 0
					&& sources.add(position.sourceIndex()) && effects.add(position.id()));
				var before = expected.get(position.id());
				if (list == proposal.newPositions()) check(before == null);
				else {
					check(before != null);
					check(before.hasSameValues(position) == (list == proposal.unchangedPositions()));
				}
				expected.put(position.id(), position);
			}
		}
		for (int source = 0; source < sources.size(); source++) check(sources.contains(source));
		Map<java.util.UUID, ProposedOrganisationPosition> positions = new HashMap<>();
		for (var position : proposal.expectedState().positions()) check(positions.putIfAbsent(position.id(), position) == null);
		check(expected.equals(positions));
		check(positions.size() <= OrganisationJsonLimits.MAX_ARRAY_ENTRIES && people.size() <= OrganisationJsonLimits.MAX_ARRAY_ENTRIES
			&& teams.size() <= OrganisationJsonLimits.MAX_ARRAY_ENTRIES && roles.size() <= OrganisationJsonLimits.MAX_ARRAY_ENTRIES);
		Set<OrganisationImportReference> occupants = new HashSet<>();
		for (var position : positions.values()) {
			check(roles.contains(position.jobRole()) && (position.team() == null || teams.contains(position.team())));
			check(position.managerPositionId() == null || positions.containsKey(position.managerPositionId()));
			check(position.occupant() == null || people.containsKey(position.occupant()) && occupants.add(position.occupant()));
		}
		for (var person : people.values()) check(person.onboardingState() == UserOnboardingState.PROVISIONED || occupants.contains(person.reference()));
		Set<java.util.UUID> complete = new HashSet<>();
		for (var start : positions.keySet()) {
			Set<java.util.UUID> path = new HashSet<>();
			var current = start;
			while (current != null && !complete.contains(current)) {
				check(path.add(current));
				current = positions.get(current).managerPositionId();
			}
			complete.addAll(path);
		}
	}

	private static void validateSource(ProposedOrganisationPerson person, Set<Integer> sources,
			Set<OrganisationImportReference> effects) {
		check(person.sourceIndex() != null && person.sourceIndex() >= 0 && sources.add(person.sourceIndex()) && effects.add(person.reference()));
	}
	private static <T> Map<OrganisationImportReference, T> index(List<T> values, Function<T, OrganisationImportReference> reference) {
		Map<OrganisationImportReference, T> indexed = new HashMap<>();
		for (T value : values) {
			var key = reference.apply(value);
			check(key != null && indexed.putIfAbsent(key, value) == null);
		}
		return indexed;
	}
	private static void validateProposedKey(OrganisationImportReference reference, String key) {
		if (reference instanceof OrganisationImportReference.Proposed proposed) check(key.equals(proposed.normalizedKey()));
	}
	private static boolean validFullName(String value) {
		return value != null && !value.isBlank() && value.length() <= OrganisationDocumentValidator.MAX_NAME_LENGTH;
	}
	private static boolean validName(String value) {
		return value != null && !value.isBlank() && value.strip().length() <= OrganisationDocumentValidator.MAX_NAME_LENGTH;
	}
	private static void check(boolean valid) {
		if (!valid) throw new IllegalStateException("Organisation import proposal is invalid");
	}
}
