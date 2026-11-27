package com.jm.simpleorgchart.orgimport;

import java.util.Objects;

import io.swagger.v3.oas.annotations.media.Schema;

/** A reviewable difference between an existing team's current and imported colours. */
@Schema(name = "TeamColourConflict")
public record TeamColourConflict(
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String teamName,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, pattern = "^#[0-9a-fA-F]{6}$") String currentColour,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, pattern = "^#[0-9a-fA-F]{6}$") String importedColour) {

	public TeamColourConflict {
		teamName = Objects.requireNonNull(teamName, "Team name is required");
		currentColour = Objects.requireNonNull(currentColour, "Current colour is required");
		importedColour = Objects.requireNonNull(importedColour, "Imported colour is required");
	}
}
