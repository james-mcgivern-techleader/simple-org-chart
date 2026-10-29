package com.jm.simpleorgchart.userimport;

public record UserImportStrongEtag(String value) {

	public UserImportStrongEtag {
		if (value == null || value.length() < 2 || value.charAt(0) != '"'
				|| value.charAt(value.length() - 1) != '"') {
			throw new IllegalArgumentException("Exactly one strong ETag is required");
		}
		for (int index = 1; index < value.length() - 1; index++) {
			char character = value.charAt(index);
			if (character <= ' ' || character == '"' || Character.isISOControl(character) || character > 0xff) {
				throw new IllegalArgumentException("Exactly one strong ETag is required");
			}
		}
	}

	public static UserImportStrongEtag parse(String value) {
		return new UserImportStrongEtag(value);
	}
}
