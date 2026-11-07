package com.jm.simpleorgchart.orgimport;

import java.util.Objects;

/** A reviewable difference between an existing team's current and imported colours. */
public record TeamColourConflict(String teamName, String currentColour, String importedColour) {

	public TeamColourConflict {
		teamName = Objects.requireNonNull(teamName, "Team name is required");
		currentColour = Objects.requireNonNull(currentColour, "Current colour is required");
		importedColour = Objects.requireNonNull(importedColour, "Imported colour is required");
	}
}
