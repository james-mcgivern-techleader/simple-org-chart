package com.jm.simpleorgchart.userimport;

import java.util.Objects;

public record UserImportDraftSettings(
		UserImportMappings mappings,
		ExistingEmailStrategy existingEmailStrategy) {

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
