package com.jm.simpleorgchart.orgimport;

import java.util.Objects;

/** A saved colour choice bound to the exact conflict values shown to the administrator. */
public record TeamColourDecision(
		String teamName,
		String currentColour,
		String importedColour,
		TeamColourResolution resolution) {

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
