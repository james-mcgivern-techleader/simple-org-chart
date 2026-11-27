package com.jm.simpleorgchart.importworkflow;

import java.util.Objects;
import java.util.UUID;

public final class CanonicalUuid {

	private CanonicalUuid() {
	}

	public static UUID parse(String value, String invalidMessage) {
		Objects.requireNonNull(invalidMessage, "Invalid UUID message is required");
		if (value == null || value.length() != 36) {
			throw new IllegalArgumentException(invalidMessage);
		}
		UUID parsed;
		try {
			parsed = UUID.fromString(value);
		}
		catch (IllegalArgumentException exception) {
			throw new IllegalArgumentException(invalidMessage);
		}
		if (!parsed.toString().equals(value)) {
			throw new IllegalArgumentException(invalidMessage);
		}
		return parsed;
	}
}
