package com.jm.simpleorgchart.orgimport;

/** Stable, safe diagnostics for organisation JSON input. */
public enum OrganisationImportIssueCode {
	FILE_TOO_LARGE("Organisation JSON must not exceed 5 MB"),
	INVALID_UTF8("Organisation JSON must be UTF-8"),
	MALFORMED_JSON("Organisation JSON is malformed"),
	DUPLICATE_OBJECT_KEY("Organisation JSON must not contain duplicate object keys"),
	NON_OBJECT_ROOT("Organisation JSON must contain an object root"),
	MISSING_ORG_VERSION("Organisation JSON must contain orgVersion"),
	UNSUPPORTED_VERSION("Organisation JSON version is not supported"),
	MISSING_TOP_LEVEL_ARRAY("Organisation JSON must contain teams, jobRoles, and people arrays"),
	UNKNOWN_PROPERTY("Organisation JSON contains an unknown property"),
	WRONG_JSON_TYPE("Organisation JSON contains a value with the wrong type"),
	TOO_MANY_ENTRIES("Organisation JSON arrays must not contain more than 1,000 entries");

	private final String message;

	OrganisationImportIssueCode(String message) {
		this.message = message;
	}

	public String message() {
		return message;
	}
}
