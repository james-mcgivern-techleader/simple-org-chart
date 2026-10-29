package com.jm.simpleorgchart.userimport;

import jakarta.validation.constraints.NotNull;

public record UserImportPreviewSettingsRequest(
		@NotNull FirstRow firstRow,
		@NotNull UserImportMappings mappings,
		@NotNull ExistingEmailStrategy existingEmailStrategy) {

	public UserImportPreviewSettings toSettings() {
		return new UserImportPreviewSettings(firstRow, mappings, existingEmailStrategy);
	}
}
