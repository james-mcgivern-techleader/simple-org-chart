package com.jm.simpleorgchart.history;

import java.util.Objects;

/** Explicit stable discriminator and uncompressed JSON payload; no Java class names on the wire. */
public record EncodedHistoryEvent(String stableType, int schemaVersion, String payload) {
	public EncodedHistoryEvent {
		Objects.requireNonNull(stableType, "Event type is required");
		Objects.requireNonNull(payload, "Event payload is required");
	}
}
