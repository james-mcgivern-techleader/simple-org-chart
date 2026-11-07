package com.jm.simpleorgchart.orgimport;

import java.util.Objects;
import java.util.UUID;

public record OrganisationImportIdempotencyKey(UUID value) {

	public OrganisationImportIdempotencyKey {
		Objects.requireNonNull(value, "Idempotency key is required");
	}

	public static OrganisationImportIdempotencyKey parse(String value) {
		if (value == null || value.length() != 36) {
			throw new IllegalArgumentException("Idempotency key must be a canonical UUID");
		}
		UUID parsed;
		try {
			parsed = UUID.fromString(value);
		} catch (IllegalArgumentException exception) {
			throw new IllegalArgumentException("Idempotency key must be a canonical UUID");
		}
		if (!parsed.toString().equals(value)) {
			throw new IllegalArgumentException("Idempotency key must be a canonical UUID");
		}
		return new OrganisationImportIdempotencyKey(parsed);
	}
}
