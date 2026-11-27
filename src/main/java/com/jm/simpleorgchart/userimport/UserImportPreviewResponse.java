package com.jm.simpleorgchart.userimport;

import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonIgnore;

public record UserImportPreviewResponse(
		UUID id,
		@JsonIgnore String etag,
		FirstRow firstRow,
		ExistingEmailStrategy existingEmailStrategy,
		UserImportMappings mappings,
		long capturedOrganisationRevision,
		long currentOrganisationRevision,
		boolean valid,
		boolean stale,
		boolean confirmed,
		boolean confirmable,
		List<Row> rows,
		List<Error> errors,
		List<NewTeam> newTeams,
		List<NewJobRole> newJobRoles,
		Summary summary) {

	public record Row(
			long recordNumber,
			UserImportRowAction action,
			UUID existingUserId,
			Values values,
			List<UserImportOverwriteField> overwriteFields,
			List<UserImportIssueCode> errorCodes) {
	}

	public record Values(
			String fullName,
			String email,
			String managerEmail,
			String teamName,
			String jobRoleName,
			String supplierName,
			Boolean isAdmin) {
	}

	public record Error(
			UserImportIssueCode code,
			UserImportIssuePhase phase,
			Long recordNumber,
			UserImportField field,
			String sourceHeader,
			Integer sourceColumn,
			String message) {
	}

	public record NewTeam(
			String name,
			String colour,
			int referencedRowCount) {
	}

	public record NewJobRole(
			String name,
			int referencedRowCount) {
	}

	public record Summary(
			int totalRows,
			int createRows,
			int replaceRows,
			int skipRows,
			int invalidRows,
			int errorCount,
			int overwriteRows,
			int newTeams,
			int newJobRoles,
			int proposedAdministratorCount) {
	}
}
