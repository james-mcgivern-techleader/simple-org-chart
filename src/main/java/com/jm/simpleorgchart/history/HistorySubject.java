package com.jm.simpleorgchart.history;

import java.util.Objects;
import java.util.UUID;

/** Display identity captured with the event; never resolved from current state. */
public record HistorySubject(String type, UUID id, String displayName) {
	public HistorySubject {
		Objects.requireNonNull(type, "Subject type is required");
		Objects.requireNonNull(id, "Subject ID is required");
		Objects.requireNonNull(displayName, "Subject display name is required");
		if (type.isBlank() || displayName.isBlank()) throw new IllegalArgumentException("Subject labels must not be blank");
	}
}
