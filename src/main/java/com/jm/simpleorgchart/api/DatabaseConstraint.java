package com.jm.simpleorgchart.api;

import java.util.Optional;

import org.hibernate.exception.ConstraintViolationException;
import org.postgresql.util.PSQLException;

public final class DatabaseConstraint {

	private DatabaseConstraint() {
	}

	public static Optional<String> name(Throwable throwable) {
		Optional<String> postgresName = Optional.empty();
		for (Throwable current = throwable; current != null; current = current.getCause()) {
			if (current instanceof ConstraintViolationException violation) {
				Optional<String> name = nonBlank(violation.getConstraintName());
				if (name.isPresent()) {
					return name;
				}
			}
			if (postgresName.isEmpty() && current instanceof PSQLException postgres
					&& postgres.getServerErrorMessage() != null) {
				postgresName = nonBlank(postgres.getServerErrorMessage().getConstraint());
			}
		}
		return postgresName;
	}

	private static Optional<String> nonBlank(String value) {
		return value == null || value.isBlank() ? Optional.empty() : Optional.of(value);
	}
}
