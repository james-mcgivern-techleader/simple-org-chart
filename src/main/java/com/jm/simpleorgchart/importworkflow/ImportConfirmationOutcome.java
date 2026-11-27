package com.jm.simpleorgchart.importworkflow;

import java.util.Objects;

public record ImportConfirmationOutcome<R>(R result, boolean applied) {

	public ImportConfirmationOutcome {
		Objects.requireNonNull(result, "Confirmation result is required");
	}
}
