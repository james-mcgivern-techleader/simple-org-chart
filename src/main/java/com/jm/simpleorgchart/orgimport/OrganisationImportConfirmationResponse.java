package com.jm.simpleorgchart.orgimport;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "OrganisationImportConfirmationResponse")
public record OrganisationImportConfirmationResponse(
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID previewId,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") long organisationRevision,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) Summary summary) {

	public static OrganisationImportConfirmationResponse from(OrganisationImportConfirmationResult result) {
		return new OrganisationImportConfirmationResponse(
				result.previewId(),
				result.organisationRevision(),
				new Summary(
						result.createdPeople(),
						result.updatedPeople(),
						result.createdTeams(),
						result.recolouredTeams(),
						result.createdJobRoles(),
						result.createdPositions(),
						result.updatedPositions(),
						result.vacantPositions()));
	}

	@Schema(name = "OrganisationImportConfirmationSummary")
	public record Summary(
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") int createdPeople,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") int updatedPeople,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") int createdTeams,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") int recolouredTeams,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") int createdJobRoles,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") int createdPositions,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") int updatedPositions,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") int vacantPositions) {
	}
}
