package com.jm.simpleorgchart.orgimport;

import java.util.List;
import java.util.Objects;

import com.fasterxml.jackson.annotation.JsonIgnore;

import io.swagger.v3.oas.annotations.media.Schema;

/** Portable unreleased v1 contract. Nullable entry values are retained for semantic review. */
@Schema(name = "OrganisationDocumentV1")
public record OrganisationDocumentV1(
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") int orgVersion,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<TeamEntry> teams,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<JobRoleEntry> jobRoles,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<PositionEntry> positions,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<PersonEntry> people) {

	public OrganisationDocumentV1 {
		teams = List.copyOf(Objects.requireNonNull(teams, "Teams are required"));
		jobRoles = List.copyOf(Objects.requireNonNull(jobRoles, "Job roles are required"));
		positions = List.copyOf(Objects.requireNonNull(positions, "Positions are required"));
		people = List.copyOf(Objects.requireNonNull(people, "People are required"));
	}

	@Schema(name = "OrganisationDocumentV1TeamEntry")
	public record TeamEntry(
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, pattern = "^#[0-9a-fA-F]{6}$") String colour) { }
	@Schema(name = "OrganisationDocumentV1JobRoleEntry")
	public record JobRoleEntry(
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name) { }

	@Schema(name = "OrganisationDocumentV1PositionEntry")
	public record PositionEntry(
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String id,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String jobRole,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) String team,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) String managerPositionId,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) String occupantEmail,
			@JsonIgnore List<String> missingNullableProperties) {
		public PositionEntry {
			missingNullableProperties = List.copyOf(missingNullableProperties);
		}
		public PositionEntry(String id, String jobRole, String team, String managerPositionId, String occupantEmail) {
			this(id, jobRole, team, managerPositionId, occupantEmail, List.of());
		}
	}

	@Schema(name = "OrganisationDocumentV1PersonEntry")
	public record PersonEntry(
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String fullName,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String email,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) String supplierName,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) Boolean administrator,
			@JsonIgnore List<String> missingNullableProperties) {
		public PersonEntry {
			missingNullableProperties = List.copyOf(missingNullableProperties);
		}
		public PersonEntry(String fullName, String email, String supplierName, Boolean administrator) {
			this(fullName, email, supplierName, administrator, List.of());
		}

	}
}
