package com.jm.simpleorgchart.orgimport;

import java.util.UUID;

public record OrganisationImportConfirmationResponse(
		UUID previewId,
		long organisationRevision,
		Summary summary) {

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

	public record Summary(
			int createdPeople,
			int updatedPeople,
			int createdTeams,
			int recolouredTeams,
			int createdJobRoles,
			int createdPositions,
			int updatedPositions,
			int vacantPositions) {
	}
}
