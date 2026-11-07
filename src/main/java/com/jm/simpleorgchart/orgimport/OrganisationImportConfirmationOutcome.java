package com.jm.simpleorgchart.orgimport;

import java.util.Objects;

public record OrganisationImportConfirmationOutcome(OrganisationImportConfirmationResult result, boolean applied) {

	public OrganisationImportConfirmationOutcome {
		Objects.requireNonNull(result, "Confirmation result is required");
	}
}
