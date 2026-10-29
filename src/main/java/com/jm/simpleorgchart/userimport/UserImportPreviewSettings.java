package com.jm.simpleorgchart.userimport;

import java.util.Objects;

public record UserImportPreviewSettings(
		FirstRow firstRow,
		UserImportMappings mappings,
		ExistingEmailStrategy existingEmailStrategy) {

	public UserImportPreviewSettings {
		Objects.requireNonNull(firstRow, "First row mode is required");
		Objects.requireNonNull(mappings, "Import mappings are required");
		Objects.requireNonNull(existingEmailStrategy, "Existing email strategy is required");
	}
}
