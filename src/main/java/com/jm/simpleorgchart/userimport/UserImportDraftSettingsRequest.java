package com.jm.simpleorgchart.userimport;

import java.util.Objects;

import jakarta.validation.constraints.NotNull;

public record UserImportDraftSettingsRequest(
		@NotNull UserImportMappings mappings,
		@NotNull ExistingEmailStrategy existingEmailStrategy) {

	public UserImportDraftSettingsRequest {
		Objects.requireNonNull(mappings, "Import mappings are required");
		Objects.requireNonNull(existingEmailStrategy, "Existing email strategy is required");
	}

	public UserImportDraftSettings toSettings() {
		return new UserImportDraftSettings(mappings, existingEmailStrategy);
	}
}
