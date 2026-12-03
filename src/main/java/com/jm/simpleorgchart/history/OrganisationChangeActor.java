package com.jm.simpleorgchart.history;

import java.util.Objects;
import java.util.UUID;

/** Durable local identity snapshot; deliberately carries no authentication claims. */
public record OrganisationChangeActor(UUID id, String displayName) {
	public OrganisationChangeActor {
		Objects.requireNonNull(id, "Local actor ID is required");
		Objects.requireNonNull(displayName, "Actor display name is required");
		if (displayName.isBlank() || displayName.length() > 255) throw new IllegalArgumentException("Invalid actor display name");
	}
}
