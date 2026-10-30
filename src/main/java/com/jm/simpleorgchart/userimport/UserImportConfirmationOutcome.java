package com.jm.simpleorgchart.userimport;

import java.util.Objects;

public record UserImportConfirmationOutcome(UserImportConfirmationResult result, boolean applied) {

	public UserImportConfirmationOutcome {
		Objects.requireNonNull(result, "Confirmation result is required");
	}
}
