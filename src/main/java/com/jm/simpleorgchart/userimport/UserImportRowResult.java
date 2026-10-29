package com.jm.simpleorgchart.userimport;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

public record UserImportRowResult(
		long recordNumber,
		UserImportRowAction action,
		UUID existingUserId,
		UserImportRowValues values,
		List<UserImportOverwriteField> overwriteFields,
		List<UserImportIssueCode> errorCodes) {

	public UserImportRowResult {
		Objects.requireNonNull(action, "Row action is required");
		Objects.requireNonNull(values, "Row values are required");
		overwriteFields = List.copyOf(overwriteFields);
		errorCodes = List.copyOf(errorCodes);
	}
}
