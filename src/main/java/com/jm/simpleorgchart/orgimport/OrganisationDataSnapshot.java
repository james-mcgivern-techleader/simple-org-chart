package com.jm.simpleorgchart.orgimport;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.UserOnboardingState;
import com.jm.simpleorgchart.user.UserRole;

/** Immutable internal organisation state used to produce portable documents. */
public record OrganisationDataSnapshot(
		List<PersonSnapshot> people,
		List<PositionSnapshot> positions,
		List<TeamSnapshot> teams,
		List<JobRoleSnapshot> jobRoles) {

	public OrganisationDataSnapshot {
		people = List.copyOf(Objects.requireNonNull(people, "People are required"));
		positions = List.copyOf(Objects.requireNonNull(positions, "Positions are required"));
		teams = List.copyOf(Objects.requireNonNull(teams, "Teams are required"));
		jobRoles = List.copyOf(Objects.requireNonNull(jobRoles, "Job roles are required"));
		uniqueIds(people, PersonSnapshot::id, "person");
		uniqueIds(positions, PositionSnapshot::id, "position");
		uniqueIds(teams, TeamSnapshot::id, "team");
		uniqueIds(jobRoles, JobRoleSnapshot::id, "job role");
	}

	@Deprecated
	public OrganisationDataSnapshot(List<PersonSnapshot> people, List<TeamSnapshot> teams, List<JobRoleSnapshot> roles) {
		this(people, List.of(), teams, roles);
	}

	public record PositionSnapshot(UUID id, UUID jobRoleId, UUID teamId, UUID managerPositionId, UUID occupantId) {
		public PositionSnapshot {
			Objects.requireNonNull(id, "Position ID is required");
			Objects.requireNonNull(jobRoleId, "Position job role is required");
		}
	}

	public record PersonSnapshot(
			UUID id,
			String fullName,
			EmailAddress email,
			String supplierName,
			Set<UserRole> roles,
			UserOnboardingState onboardingState) {

		// Source-only Task 10 adapters. No structural state is stored on a person.
		@Deprecated
		public PersonSnapshot(UUID id, String name, EmailAddress email, UUID manager, UUID team, UUID role,
				String supplier, Set<UserRole> roles, UserOnboardingState state) {
			this(id, name, email, supplier, roles, state);
		}
		@Deprecated public UUID managerId() { throw stagedImport(); }
		@Deprecated public UUID teamId() { throw stagedImport(); }
		@Deprecated public UUID jobRoleId() { throw stagedImport(); }
		private static UnsupportedOperationException stagedImport() {
			return new UnsupportedOperationException("Position-aware organisation import is not implemented yet");
		}

		public PersonSnapshot {
			id = Objects.requireNonNull(id, "Person ID is required");
			fullName = Objects.requireNonNull(fullName, "Person full name is required");
			email = Objects.requireNonNull(email, "Person email is required");
			roles = Set.copyOf(Objects.requireNonNull(roles, "Person roles are required"));
			onboardingState = Objects.requireNonNull(onboardingState, "Person onboarding state is required");
		}
	}

	public record TeamSnapshot(UUID id, String name, String colour) {

		public TeamSnapshot {
			id = Objects.requireNonNull(id, "Team ID is required");
			name = Objects.requireNonNull(name, "Team name is required");
			colour = Objects.requireNonNull(colour, "Team colour is required");
		}
	}

	public record JobRoleSnapshot(UUID id, String name) {

		public JobRoleSnapshot {
			id = Objects.requireNonNull(id, "Job role ID is required");
			name = Objects.requireNonNull(name, "Job role name is required");
		}
	}

	private static <T> void uniqueIds(List<T> values, IdExtractor<T> extractor, String label) {
		Set<UUID> ids = new HashSet<>();
		for (T value : values) {
			if (value == null || !ids.add(extractor.id(value))) {
				throw new IllegalArgumentException("Duplicate or missing " + label + " ID");
			}
		}
	}

	@FunctionalInterface
	private interface IdExtractor<T> {
		UUID id(T value);
	}
}
