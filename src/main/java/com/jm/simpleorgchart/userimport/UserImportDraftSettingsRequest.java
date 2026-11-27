package com.jm.simpleorgchart.userimport;

import java.util.Objects;

import jakarta.validation.constraints.NotNull;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "UserImportDraftSettingsRequest")
public record UserImportDraftSettingsRequest(
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, ref = "#/components/schemas/UserImportMappingsRequest") @NotNull UserImportMappings mappings,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) @NotNull ExistingEmailStrategy existingEmailStrategy) {

	public UserImportDraftSettingsRequest {
		Objects.requireNonNull(mappings, "Import mappings are required");
		Objects.requireNonNull(existingEmailStrategy, "Existing email strategy is required");
	}

	public UserImportDraftSettings toSettings() {
		return new UserImportDraftSettings(mappings, existingEmailStrategy);
	}
}
