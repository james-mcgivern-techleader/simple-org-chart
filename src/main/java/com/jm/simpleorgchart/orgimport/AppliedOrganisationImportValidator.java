package com.jm.simpleorgchart.orgimport;

import static com.jm.simpleorgchart.user.UserRole.ADMIN;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

/** Independent comparison against persisted values, including every omitted baseline record. */
public final class AppliedOrganisationImportValidator {

	public record AppliedReferences(Map<OrganisationImportReference, UUID> people,
			Map<OrganisationImportReference, UUID> teams, Map<OrganisationImportReference, UUID> jobRoles) {
		public AppliedReferences {
			people = Map.copyOf(people);
			teams = Map.copyOf(teams);
			jobRoles = Map.copyOf(jobRoles);
		}
	}

	public void validate(OrganisationImportProposal proposal, AppliedReferences references, OrganisationDataSnapshot actual) {
		try {
			var expectedPeople = index(proposal.expectedState().people(), p -> resolve(p.reference(), references.people()), p ->
				new OrganisationDataSnapshot.PersonSnapshot(resolve(p.reference(), references.people()), p.fullName(), p.email(),
					p.supplierName(), p.roles(), p.onboardingState()));
			var expectedTeams = index(proposal.expectedState().teams(), t -> resolve(t.reference(), references.teams()), t ->
				new OrganisationDataSnapshot.TeamSnapshot(resolve(t.reference(), references.teams()), t.name(), t.colour()));
			var expectedRoles = index(proposal.expectedState().jobRoles(), r -> resolve(r.reference(), references.jobRoles()), r ->
				new OrganisationDataSnapshot.JobRoleSnapshot(resolve(r.reference(), references.jobRoles()), r.name()));
			var expectedPositions = index(proposal.expectedState().positions(), ProposedOrganisationPosition::id, p ->
				new OrganisationDataSnapshot.PositionSnapshot(p.id(), resolve(p.jobRole(), references.jobRoles()), resolve(p.team(), references.teams()),
					p.managerPositionId(), resolve(p.occupant(), references.people())));
			var positions = index(actual.positions(), OrganisationDataSnapshot.PositionSnapshot::id, Function.identity());
			var people = index(actual.people(), OrganisationDataSnapshot.PersonSnapshot::id, Function.identity());
			var teams = index(actual.teams(), OrganisationDataSnapshot.TeamSnapshot::id, Function.identity());
			var roles = index(actual.jobRoles(), OrganisationDataSnapshot.JobRoleSnapshot::id, Function.identity());
			require(expectedPeople.equals(people) && expectedTeams.equals(teams) && expectedRoles.equals(roles) && expectedPositions.equals(positions));
			var replacedIds = new HashSet<UUID>();
			proposal.replacements().forEach(p -> replacedIds.add(resolve(p.reference(), references.people())));
			for (var before : proposal.baseline().snapshot().people()) {
				if (!replacedIds.contains(before.id())) require(before.equals(people.get(before.id())));
			}
			var recolouredIds = new HashSet<UUID>();
			proposal.teamColourUpdates().forEach(t -> recolouredIds.add(resolve(t.reference(), references.teams())));
			for (var before : proposal.baseline().snapshot().teams()) {
				if (!recolouredIds.contains(before.id())) require(before.equals(teams.get(before.id())));
			}
			for (var before : proposal.baseline().snapshot().jobRoles()) require(before.equals(roles.get(before.id())));
			require(people.values().stream().anyMatch(p -> p.roles().contains(ADMIN)));
			require(people.get(proposal.actorId()).roles().contains(ADMIN));
			Set<UUID> complete = new HashSet<>();
			for (UUID start : positions.keySet()) {
				Set<UUID> path = new HashSet<>();
				UUID current = start;
				while (current != null && !complete.contains(current)) {
					require(path.add(current) && positions.containsKey(current));
					current = positions.get(current).managerPositionId();
				}
				complete.addAll(path);
			}
		} catch (RuntimeException exception) {
			throw new IllegalStateException("Applied organisation import is invalid");
		}
	}

	private static UUID resolve(OrganisationImportReference reference, Map<OrganisationImportReference, UUID> ids) {
		if (reference == null) return null;
		if (reference instanceof OrganisationImportReference.Existing existing) return existing.id();
		return Objects.requireNonNull(ids.get(reference));
	}

	private static <T, R> Map<UUID, R> index(Iterable<T> values, Function<T, UUID> id, Function<T, R> convert) {
		var indexed = new HashMap<UUID, R>();
		for (T value : values) require(indexed.putIfAbsent(id.apply(value), convert.apply(value)) == null);
		return indexed;
	}

	private static void require(boolean valid) {
		if (!valid) throw new IllegalStateException("Applied organisation import is invalid");
	}
}
