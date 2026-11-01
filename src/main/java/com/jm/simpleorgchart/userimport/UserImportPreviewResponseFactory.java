package com.jm.simpleorgchart.userimport;

import java.util.List;

import org.springframework.stereotype.Component;

@Component
public class UserImportPreviewResponseFactory {

	public UserImportPreviewResponse create(UserImportPreviewView view) {
		StoredUserImportPreview preview = view.preview();
		List<UserImportPreviewResponse.Row> rows = preview.rows().stream()
				.map(UserImportPreviewResponseFactory::row)
				.toList();
		List<UserImportPreviewResponse.Error> errors = preview.issues().stream()
				.map(UserImportPreviewResponseFactory::error)
				.toList();
		List<UserImportPreviewResponse.NewTeam> newTeams = preview.newTeams().stream()
				.map(team -> new UserImportPreviewResponse.NewTeam(
						team.name(), team.colour(), team.referencedRowCount()))
				.toList();
		List<UserImportPreviewResponse.NewJobRole> newJobRoles = preview.newJobRoles().stream()
				.map(jobRole -> new UserImportPreviewResponse.NewJobRole(
						jobRole.name(), jobRole.referencedRowCount()))
				.toList();
		return new UserImportPreviewResponse(
				preview.id(),
				UserImportPreviewEtag.from(view),
				preview.settings().firstRow(),
				preview.settings().existingEmailStrategy(),
				preview.settings().mappings(),
				preview.capturedOrganisationRevision(),
				view.currentOrganisationRevision(),
				view.valid(),
				view.stale(),
				view.confirmed(),
				view.confirmable(),
				view.revalidatable(),
				rows,
				errors,
				newTeams,
				newJobRoles,
				summary(preview));
	}

	private static UserImportPreviewResponse.Row row(UserImportRowResult row) {
		UserImportRowValues values = row.values();
		return new UserImportPreviewResponse.Row(
				row.recordNumber(),
				row.action(),
				row.existingUserId(),
				new UserImportPreviewResponse.Values(
						values.fullName(),
						values.email(),
						values.managerEmail(),
						values.teamName(),
						values.jobRoleName(),
						values.supplierName(),
						values.isAdmin()),
				row.overwriteFields(),
				row.errorCodes());
	}

	private static UserImportPreviewResponse.Error error(UserImportIssue issue) {
		return new UserImportPreviewResponse.Error(
				issue.code(),
				issue.phase(),
				issue.recordNumber(),
				issue.field(),
				issue.sourceHeader(),
				issue.sourceColumn(),
				issue.message());
	}

	private static UserImportPreviewResponse.Summary summary(StoredUserImportPreview preview) {
		return new UserImportPreviewResponse.Summary(
				preview.parsedRowCount(),
				count(preview.rows(), UserImportRowAction.CREATE),
				count(preview.rows(), UserImportRowAction.REPLACE),
				count(preview.rows(), UserImportRowAction.SKIP),
				count(preview.rows(), UserImportRowAction.INVALID),
				preview.issues().size(),
				(int) preview.rows().stream()
						.filter(row -> row.action() == UserImportRowAction.REPLACE)
						.filter(row -> !row.overwriteFields().isEmpty())
						.count(),
				preview.newTeams().size(),
				preview.newJobRoles().size(),
				preview.proposedAdministratorCount());
	}

	private static int count(List<UserImportRowResult> rows, UserImportRowAction action) {
		return (int) rows.stream().filter(row -> row.action() == action).count();
	}
}
