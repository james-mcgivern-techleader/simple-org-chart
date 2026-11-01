package com.jm.simpleorgchart.userimport;

import java.util.List;
import java.util.UUID;

public record UserImportPreviewResponse(
		UUID id,
		String etag,
		FirstRow firstRow,
		ExistingEmailStrategy existingEmailStrategy,
		UserImportMappings mappings,
		Long capturedOrganisationRevision,
		Long currentOrganisationRevision,
		boolean valid,
		boolean stale,
		boolean confirmed,
		boolean confirmable,
		boolean revalidatable,
		List<Row> rows,
		List<Error> errors,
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

	public record Summary(
			int totalRows,
			int createRows,
			int replaceRows,
			int skipRows,
			int invalidRows,
			int errorCount,
			int overwriteRows,
			int newTeams,
			int newJobRoles) {
	}
}
