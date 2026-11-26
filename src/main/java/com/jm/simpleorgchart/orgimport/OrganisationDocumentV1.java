package com.jm.simpleorgchart.orgimport;

import java.util.List;
import java.util.Objects;

import com.fasterxml.jackson.annotation.JsonIgnore;

/** Portable unreleased v1 contract. Nullable entry values are retained for semantic review. */
public record OrganisationDocumentV1(
		int orgVersion,
		List<TeamEntry> teams,
		List<JobRoleEntry> jobRoles,
		List<PositionEntry> positions,
		List<PersonEntry> people) {

	public OrganisationDocumentV1 {
		teams = List.copyOf(Objects.requireNonNull(teams, "Teams are required"));
		jobRoles = List.copyOf(Objects.requireNonNull(jobRoles, "Job roles are required"));
		positions = List.copyOf(Objects.requireNonNull(positions, "Positions are required"));
		people = List.copyOf(Objects.requireNonNull(people, "People are required"));
	}

	// Temporary source adapters for Task 10. They do not accept the old JSON wire contract.
	@Deprecated
	public OrganisationDocumentV1(int version, List<TeamEntry> teams, List<JobRoleEntry> roles, List<PersonEntry> people) {
		this(version, teams, roles, List.of(), people);
	}

	public record TeamEntry(String name, String colour) { }
	public record JobRoleEntry(String name) { }

	public record PositionEntry(String id, String jobRole, String team, String managerPositionId, String occupantEmail,
			@JsonIgnore List<String> missingNullableProperties) {
		public PositionEntry {
			missingNullableProperties = List.copyOf(missingNullableProperties);
		}
		public PositionEntry(String id, String jobRole, String team, String managerPositionId, String occupantEmail) {
			this(id, jobRole, team, managerPositionId, occupantEmail, List.of());
		}
	}

	public record PersonEntry(String fullName, String email, String supplierName, Boolean administrator,
			@JsonIgnore List<String> missingNullableProperties) {
		public PersonEntry {
			missingNullableProperties = List.copyOf(missingNullableProperties);
		}
		public PersonEntry(String fullName, String email, String supplierName, Boolean administrator) {
			this(fullName, email, supplierName, administrator, List.of());
		}

		@Deprecated
		public PersonEntry(String fullName, String email, String jobRole, String team,
				String managerEmail, String supplierName, Boolean administrator) {
			this(fullName, email, supplierName, administrator);
		}
		@Deprecated @JsonIgnore public String jobRole() { throw stagedImport(); }
		@Deprecated @JsonIgnore public String team() { throw stagedImport(); }
		@Deprecated @JsonIgnore public String managerEmail() { throw stagedImport(); }
	}

	private static UnsupportedOperationException stagedImport() {
		return new UnsupportedOperationException("Position-aware organisation import is not implemented yet");
	}
}
