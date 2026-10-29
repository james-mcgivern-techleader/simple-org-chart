package com.jm.simpleorgchart.userimport;

import java.util.Objects;
import java.util.UUID;

public record UserImportConfirmationResult(UUID previewId, int createdUsers, int updatedUsers,
		int createdJobRoles, int createdTeams, long organisationRevision) {

	public UserImportConfirmationResult {
		Objects.requireNonNull(previewId, "Preview ID is required");
		if (createdUsers < 0 || updatedUsers < 0 || createdJobRoles < 0 || createdTeams < 0 || organisationRevision < 0) {
			throw new IllegalArgumentException("Confirmation counts and revision must be non-negative");
		}
	}
}
