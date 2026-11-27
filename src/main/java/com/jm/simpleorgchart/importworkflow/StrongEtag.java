package com.jm.simpleorgchart.importworkflow;

public record StrongEtag(String value) {

	public StrongEtag {
		if (value == null || value.length() < 2 || value.charAt(0) != '"'
				|| value.charAt(value.length() - 1) != '"') {
			throw invalid();
		}
		for (int index = 1; index < value.length() - 1; index++) {
			char character = value.charAt(index);
			if (character <= ' ' || character == '"' || Character.isISOControl(character) || character > 0xff) {
				throw invalid();
			}
		}
	}

	public static StrongEtag parse(String value) {
		return new StrongEtag(value);
	}

	private static IllegalArgumentException invalid() {
		return new IllegalArgumentException("Exactly one strong ETag is required");
	}
}
