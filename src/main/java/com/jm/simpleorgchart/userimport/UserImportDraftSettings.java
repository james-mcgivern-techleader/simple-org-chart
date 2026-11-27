package com.jm.simpleorgchart.userimport;

import java.util.Objects;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "UserImportDraftSettings")
public record UserImportDraftSettings(
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UserImportMappings mappings,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) ExistingEmailStrategy existingEmailStrategy) {

	public UserImportDraftSettings {
		Objects.requireNonNull(mappings, "Import mappings are required");
		Objects.requireNonNull(existingEmailStrategy, "Existing email strategy is required");
	}

	public static UserImportDraftSettings blank() {
		return new UserImportDraftSettings(
				new UserImportMappings(null, null, null, null, null, null, null, null),
				ExistingEmailStrategy.ERROR);
	}
}
