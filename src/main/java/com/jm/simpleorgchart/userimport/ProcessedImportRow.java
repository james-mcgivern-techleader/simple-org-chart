package com.jm.simpleorgchart.userimport;

import java.util.Objects;
import java.util.UUID;

record ProcessedImportRow(
		long recordNumber,
		UserImportRowAction action,
		UUID existingUserId,
		UserImportRowValues values) {

	ProcessedImportRow {
		Objects.requireNonNull(action, "Row action is required");
		Objects.requireNonNull(values, "Row values are required");
	}
}
