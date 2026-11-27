package com.jm.simpleorgchart.userimport;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "UserImportConfirmationResponse")
public record UserImportConfirmationResponse(
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID previewId,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") long organisationRevision,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) Summary summary) {

	public static UserImportConfirmationResponse from(UserImportConfirmationResult result) {
		return new UserImportConfirmationResponse(
				result.previewId(),
				result.organisationRevision(),
				new Summary(result.createdUsers(), result.updatedUsers(),
						result.createdJobRoles(), result.createdTeams()));
	}

	@Schema(name = "UserImportConfirmationSummary")
	public record Summary(
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") int createdUsers,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") int updatedUsers,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") int createdJobRoles,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") int createdTeams) {
	}
}
