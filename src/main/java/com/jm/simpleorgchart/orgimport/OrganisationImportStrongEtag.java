package com.jm.simpleorgchart.orgimport;

public record OrganisationImportStrongEtag(String value) {
	public OrganisationImportStrongEtag {
		if (value == null || value.length() < 3 || value.charAt(0) != '"' || value.charAt(value.length() - 1) != '"') {
			throw invalid();
		}
		for (int index = 1; index < value.length() - 1; index++) {
			char character = value.charAt(index);
			if (character <= ' ' || character == '"' || Character.isISOControl(character) || character > 0xff) throw invalid();
		}
	}
	public static OrganisationImportStrongEtag parse(String value) { return new OrganisationImportStrongEtag(value); }
	private static IllegalArgumentException invalid() { return new IllegalArgumentException("Exactly one strong ETag is required"); }
}
