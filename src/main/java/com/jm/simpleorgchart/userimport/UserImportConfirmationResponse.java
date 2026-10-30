package com.jm.simpleorgchart.userimport;

import java.util.UUID;

public record UserImportConfirmationResponse(
		UUID previewId,
		int createdUsers,
		int updatedUsers,
		int createdJobRoles,
		int createdTeams,
		long organisationRevision) {

	public static UserImportConfirmationResponse from(UserImportConfirmationResult result) {
		return new UserImportConfirmationResponse(
				result.previewId(),
				result.createdUsers(),
				result.updatedUsers(),
				result.createdJobRoles(),
				result.createdTeams(),
				result.organisationRevision());
	}
}
