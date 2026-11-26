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
	MISSING_TOP_LEVEL_ARRAY("Organisation JSON must contain teams, jobRoles, positions, and people arrays"),
	UNKNOWN_PROPERTY("Organisation JSON contains an unknown property"),
	WRONG_JSON_TYPE("Organisation JSON contains a value with the wrong type"),
	TOO_MANY_ENTRIES("Organisation JSON arrays must not contain more than 1,000 entries"),
	REQUIRED_VALUE("Organisation JSON contains a missing required value"),
	BLANK_VALUE("Organisation JSON contains a blank required value"),
	VALUE_TOO_LONG("Organisation JSON contains a value that exceeds its maximum length"),
	INVALID_EMAIL("Organisation JSON contains an invalid email address"),
	INVALID_COLOUR("Organisation JSON contains an invalid team colour"),
	DUPLICATE_TEAM_NAME("Organisation JSON contains duplicate team names"),
	DUPLICATE_JOB_ROLE_NAME("Organisation JSON contains duplicate job role names"),
	DUPLICATE_PERSON_EMAIL("Organisation JSON contains duplicate person email addresses"),
	INVALID_POSITION_ID("Organisation JSON contains an invalid position UUID"),
	DUPLICATE_POSITION_ID("Organisation JSON contains duplicate position UUIDs"),
	PERSON_POSITION_REQUIRED("Every completed person must occupy a position"),
	DUPLICATE_OCCUPANT("A person cannot occupy more than one position"),
	OCCUPANT_NOT_FOUND("Organisation JSON references a person that does not exist"),
	TEAM_NOT_FOUND("Organisation JSON references a team that does not exist"),
	JOB_ROLE_NOT_FOUND("Organisation JSON references a job role that does not exist"),
	EMAIL_ALREADY_EXISTS("Organisation JSON matches an existing person"),
	MANAGER_NOT_FOUND("Organisation JSON references a manager that does not exist"),
	SELF_MANAGER("A position cannot manage itself"),
	REPORTING_CYCLE("The proposed organisation contains a reporting cycle"),
	SELF_ADMIN_CHANGE_NOT_ALLOWED("The acting administrator cannot remove their administrator role"),
	ADMINISTRATOR_REQUIRED("The proposed organisation must retain an administrator"),
	TEAM_COLOUR_RESOLUTION_REQUIRED("A team colour difference requires a current explicit decision");

	private final String message;

	OrganisationImportIssueCode(String message) {
		this.message = message;
	}

	public String message() {
		return message;
	}
}
