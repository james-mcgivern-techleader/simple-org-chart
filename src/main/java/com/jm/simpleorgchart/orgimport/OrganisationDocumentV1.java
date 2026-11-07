package com.jm.simpleorgchart.orgimport;

import java.util.List;
import java.util.Objects;

/**
 * The portable organisation JSON document for {@code orgVersion} 1.
 *
 * <p>Entry values intentionally remain nullable here. Their domain validity belongs to the semantic
 * validation phase, after a structurally readable document has been retained for review.</p>
 */
public record OrganisationDocumentV1(
		int orgVersion,
		List<TeamEntry> teams,
		List<JobRoleEntry> jobRoles,
		List<PersonEntry> people) {

	public OrganisationDocumentV1 {
		teams = List.copyOf(Objects.requireNonNull(teams, "Teams are required"));
		jobRoles = List.copyOf(Objects.requireNonNull(jobRoles, "Job roles are required"));
		people = List.copyOf(Objects.requireNonNull(people, "People are required"));
	}

	public record TeamEntry(String name, String colour) {
	}

	public record JobRoleEntry(String name) {
	}

	public record PersonEntry(
			String fullName,
			String email,
			String jobRole,
			String team,
			String managerEmail,
			String supplierName,
			Boolean administrator,
			@com.fasterxml.jackson.annotation.JsonIgnore List<String> missingNullableProperties) {
		public PersonEntry {
			missingNullableProperties = List.copyOf(missingNullableProperties);
		}

		/** Programmatic/export entries explicitly supply all seven portable properties. */
		public PersonEntry(String fullName, String email, String jobRole, String team,
				String managerEmail, String supplierName, Boolean administrator) {
			this(fullName, email, jobRole, team, managerEmail, supplierName, administrator, List.of());
		}
	}
}
