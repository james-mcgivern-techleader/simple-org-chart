package com.jm.simpleorgchart.importworkflow;

import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

public final class CanonicalUuid {

	// UUID syntax accepted by Java and organisation documents; no version/variant restrictions.
	// Absolute end also works in JavaScript, where $ alone permits a trailing newline.
	public static final String SYNTAX_PATTERN =
			"^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}(?![\\s\\S])";
	public static final String LOWERCASE_PATTERN = SYNTAX_PATTERN.replace("a-fA-F", "a-f");
	private static final Pattern CANONICAL = Pattern.compile(LOWERCASE_PATTERN);

	private CanonicalUuid() {
	}

	public static UUID parse(String value, String invalidMessage) {
		Objects.requireNonNull(invalidMessage, "Invalid UUID message is required");
		if (value == null || !CANONICAL.matcher(value).matches()) {
			throw new IllegalArgumentException(invalidMessage);
		}
		return UUID.fromString(value);
	}
}
