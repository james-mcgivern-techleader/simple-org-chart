package com.jm.simpleorgchart.team;

public record TeamSearchQuery(String value) {

	private static final int MIN_LENGTH = 3;
	private static final int MAX_LENGTH = 200;

	public TeamSearchQuery {
		if (value == null
				|| value.length() < MIN_LENGTH
				|| value.length() > MAX_LENGTH
				|| Character.isWhitespace(value.codePointAt(0))
				|| value.codePoints().allMatch(Character::isWhitespace)) {
			throw new IllegalArgumentException(
					"Search query must be 3 to 200 characters and must not start with whitespace");
		}
	}

	public static TeamSearchQuery of(String value) {
		return new TeamSearchQuery(value);
	}

	String escapedLikeValue() {
		return value.replace("!", "!!").replace("%", "!%").replace("_", "!_");
	}
}
