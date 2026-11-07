package com.jm.simpleorgchart.orgimport;

import static java.util.Locale.ROOT;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

import com.jm.simpleorgchart.user.UserRole;

@Component
public class OrganisationExportDocumentFactory {

	public OrganisationDocumentV1 create(OrganisationDataSnapshot snapshot) {
		Objects.requireNonNull(snapshot, "Organisation snapshot is required");
		if (snapshot.people().size() > OrganisationJsonLimits.MAX_ARRAY_ENTRIES
				|| snapshot.teams().size() > OrganisationJsonLimits.MAX_ARRAY_ENTRIES
				|| snapshot.jobRoles().size() > OrganisationJsonLimits.MAX_ARRAY_ENTRIES) {
			throw new OrganisationExportLimitExceededException(snapshot);
		}
		int incompleteCount = (int) snapshot.people().stream().filter(person -> person.jobRoleId() == null).count();
		if (incompleteCount > 0) {
			throw new OrganisationExportIncompleteProfilesException(incompleteCount);
		}

		Map<UUID, OrganisationDataSnapshot.PersonSnapshot> people = index(snapshot.people(),
				OrganisationDataSnapshot.PersonSnapshot::id);
		Map<UUID, OrganisationDataSnapshot.TeamSnapshot> teams = index(snapshot.teams(),
				OrganisationDataSnapshot.TeamSnapshot::id);
		Map<UUID, OrganisationDataSnapshot.JobRoleSnapshot> jobRoles = index(snapshot.jobRoles(),
				OrganisationDataSnapshot.JobRoleSnapshot::id);
		return new OrganisationDocumentV1(1,
				snapshot.teams().stream()
						.sorted(Comparator.comparing(OrganisationDataSnapshot.TeamSnapshot::name,
								String.CASE_INSENSITIVE_ORDER).thenComparing(OrganisationDataSnapshot.TeamSnapshot::name))
						.map(team -> new OrganisationDocumentV1.TeamEntry(team.name(), team.colour().toLowerCase(ROOT)))
						.toList(),
				snapshot.jobRoles().stream()
						.sorted(Comparator.comparing(OrganisationDataSnapshot.JobRoleSnapshot::name,
								String.CASE_INSENSITIVE_ORDER).thenComparing(OrganisationDataSnapshot.JobRoleSnapshot::name))
						.map(jobRole -> new OrganisationDocumentV1.JobRoleEntry(jobRole.name()))
						.toList(),
				snapshot.people().stream()
						.sorted(Comparator.comparing(person -> person.email().value()))
						.map(person -> person(person, people, teams, jobRoles))
						.toList());
	}

	private static OrganisationDocumentV1.PersonEntry person(
			OrganisationDataSnapshot.PersonSnapshot person,
			Map<UUID, OrganisationDataSnapshot.PersonSnapshot> people,
			Map<UUID, OrganisationDataSnapshot.TeamSnapshot> teams,
			Map<UUID, OrganisationDataSnapshot.JobRoleSnapshot> jobRoles) {
		OrganisationDataSnapshot.PersonSnapshot manager = optionalPerson(people, person.managerId(), "manager");
		return new OrganisationDocumentV1.PersonEntry(
				person.fullName(),
				person.email().value(),
				require(jobRoles, person.jobRoleId(), "job role").name(),
				optionalTeam(teams, person.teamId(), "team"),
				manager == null ? null : manager.email().value(),
				person.supplierName(),
				person.roles().contains(UserRole.ADMIN));
	}

	private static <T> Map<UUID, T> index(List<T> values, Function<T, UUID> id) {
		return values.stream().collect(Collectors.toUnmodifiableMap(id, Function.identity()));
	}

	private static <T> T require(Map<UUID, T> values, UUID id, String reference) {
		T value = values.get(id);
		if (value == null) {
			throw new IllegalArgumentException("Person " + reference + " must exist in snapshot");
		}
		return value;
	}

	private static String optionalTeam(
			Map<UUID, OrganisationDataSnapshot.TeamSnapshot> values,
			UUID id,
			String reference) {
		return id == null ? null : require(values, id, reference).name();
	}

	private static OrganisationDataSnapshot.PersonSnapshot optionalPerson(
			Map<UUID, OrganisationDataSnapshot.PersonSnapshot> values,
			UUID id,
			String reference) {
		return id == null ? null : require(values, id, reference);
	}
}
