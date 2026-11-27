package com.jm.simpleorgchart.orgimport;

import java.util.Objects;

import io.swagger.v3.oas.annotations.media.Schema;

/** A saved colour choice bound to the exact conflict values shown to the administrator. */
@Schema(name = "TeamColourDecision")
public record TeamColourDecision(
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String teamName,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, pattern = "^#[0-9a-fA-F]{6}$") String currentColour,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, pattern = "^#[0-9a-fA-F]{6}$") String importedColour,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) TeamColourResolution resolution) {

	public TeamColourDecision {
		teamName = Objects.requireNonNull(teamName, "Team name is required");
		currentColour = Objects.requireNonNull(currentColour, "Current colour is required");
		importedColour = Objects.requireNonNull(importedColour, "Imported colour is required");
		resolution = Objects.requireNonNull(resolution, "Team colour resolution is required");
	}

	boolean matches(TeamColourConflict conflict) {
		return teamName.equals(conflict.teamName())
				&& currentColour.equals(conflict.currentColour())
				&& importedColour.equals(conflict.importedColour());
	}
}
