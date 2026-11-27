package com.jm.simpleorgchart.importworkflow;

import java.util.Objects;
import java.util.UUID;

public record ImportIdempotencyKey(UUID value) {

	private static final String INVALID_MESSAGE = "Idempotency key must be a canonical UUID";

	public ImportIdempotencyKey {
		Objects.requireNonNull(value, "Idempotency key is required");
	}

	public static ImportIdempotencyKey parse(String value) {
		return new ImportIdempotencyKey(CanonicalUuid.parse(value, INVALID_MESSAGE));
	}
}
