package com.jm.simpleorgchart.userimport;

import java.util.UUID;

public record UserImportConfirmationResponse(
		UUID previewId,
		long organisationRevision,
		Summary summary) {

	public static UserImportConfirmationResponse from(UserImportConfirmationResult result) {
		return new UserImportConfirmationResponse(
				result.previewId(),
				result.organisationRevision(),
				new Summary(result.createdUsers(), result.updatedUsers(),
						result.createdJobRoles(), result.createdTeams()));
	}

	public record Summary(int createdUsers, int updatedUsers, int createdJobRoles, int createdTeams) {
	}
}
