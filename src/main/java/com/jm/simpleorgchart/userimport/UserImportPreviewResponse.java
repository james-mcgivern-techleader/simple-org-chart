package com.jm.simpleorgchart.userimport;

import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonIgnore;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "UserImportPreviewResponse")
public record UserImportPreviewResponse(
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
		@JsonIgnore String etag,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) FirstRow firstRow,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) ExistingEmailStrategy existingEmailStrategy,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UserImportMappings mappings,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") long capturedOrganisationRevision,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") long currentOrganisationRevision,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean valid,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean stale,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean confirmed,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean confirmable,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Row> rows,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Error> errors,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<NewTeam> newTeams,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<NewJobRole> newJobRoles,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) Summary summary) {

	@Schema(name = "UserImportPreviewRow")
	public record Row(
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "1") long recordNumber,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UserImportRowAction action,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) UUID existingUserId,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) Values values,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<UserImportOverwriteField> overwriteFields,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<UserImportIssueCode> errorCodes) {
	}

	@Schema(name = "UserImportPreviewValues")
	public record Values(
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) String fullName,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) String email,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) String managerEmail,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) String teamName,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) String jobRoleName,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) String supplierName,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) Boolean isAdmin) {
	}

	@Schema(name = "UserImportPreviewError")
	public record Error(
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UserImportIssueCode code,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UserImportIssuePhase phase,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true, minimum = "1") Long recordNumber,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) UserImportField field,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) String sourceHeader,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true, minimum = "1") Integer sourceColumn,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String message) {
	}

	@Schema(name = "UserImportPreviewNewTeam")
	public record NewTeam(
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, pattern = "^#[0-9a-fA-F]{6}$") String colour,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") int referencedRowCount) {
	}

	@Schema(name = "UserImportPreviewNewJobRole")
	public record NewJobRole(
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") int referencedRowCount) {
	}

	@Schema(name = "UserImportPreviewSummary")
	public record Summary(
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") int totalRows,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") int createRows,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") int replaceRows,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") int skipRows,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") int invalidRows,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") int errorCount,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") int overwriteRows,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") int newTeams,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") int newJobRoles,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") int proposedAdministratorCount) {
	}
}
