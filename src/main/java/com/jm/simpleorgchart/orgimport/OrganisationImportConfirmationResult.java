package com.jm.simpleorgchart.orgimport;

import java.util.Objects;
import java.util.UUID;

public record OrganisationImportConfirmationResult(UUID previewId, int createdPeople, int updatedPeople,
		int createdTeams, int recolouredTeams, int createdJobRoles, int createdPositions, int updatedPositions, int vacantPositions, long organisationRevision) {

	public OrganisationImportConfirmationResult {
		Objects.requireNonNull(previewId, "Preview ID is required");
		if (createdPositions < 0 || updatedPositions < 0 || vacantPositions < 0 || createdPeople < 0 || updatedPeople < 0 || createdJobRoles < 0 || createdTeams < 0 || recolouredTeams < 0 || organisationRevision < 0) {
			throw new IllegalArgumentException("Confirmation counts and revision must be non-negative");
		}
	}
}
