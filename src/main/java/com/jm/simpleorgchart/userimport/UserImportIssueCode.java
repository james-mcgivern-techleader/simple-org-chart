package com.jm.simpleorgchart.userimport;

public enum UserImportIssueCode {
	FILE_TOO_LARGE("CSV file must not exceed 5 MB"),
	INVALID_UTF8("CSV file must be UTF-8"),
	EMPTY_FILE("CSV file must contain at least one record"),
	MALFORMED_CSV("CSV file is malformed"),
	TOO_MANY_ROWS("CSV file must not contain more than 1,000 data rows"),
	NO_DATA_ROWS("CSV file must contain at least one data row"),
	BLANK_HEADER("CSV headers must not be blank"),
	DUPLICATE_HEADER("CSV headers must be unique ignoring case"),
	INCONSISTENT_COLUMN_COUNT("CSV rows must match the header column count"),
	MISSING_MAPPING("Required import mapping is missing"),
	MULTIPLE_ADMINISTRATOR_MAPPINGS("Administrator mapping must use either a source column or a fixed value"),
	INVALID_TEMPLATE("Import mapping template is invalid"),
	MAPPING_TOO_COMPLEX("Import mapping template is too complex"),
	UNKNOWN_TEMPLATE_HEADER("Import mapping references an unknown header"),
	UNKNOWN_DIRECT_COLUMN("Import mapping references an unknown direct column"),
	INVALID_COLUMN_REFERENCE("Positional column reference is invalid"),
	COLUMN_OUT_OF_RANGE("Positional column reference is outside the CSV column range"),
	HEADER_REFERENCE_NOT_ALLOWED("Header references require FirstRow.HEADER"),
	REQUIRED_VALUE("Required import value is blank"),
	VALUE_TOO_LONG("Import value exceeds the maximum length"),
	INVALID_EMAIL("Import email value is invalid"),
	INVALID_BOOLEAN("Administrator value must be true or false"),
	DUPLICATE_CSV_EMAIL("Email appears more than once in the CSV"),
	EXISTING_EMAIL_CONFLICT("Email already belongs to an existing user"),
	MANAGER_NOT_FOUND("Manager email does not resolve to a user"),
	SELF_MANAGER("A user cannot be their own manager"),
	REPORTING_CYCLE("Reporting line would create a cycle"),
	SELF_ADMIN_CHANGE_NOT_ALLOWED("An administrator cannot remove their own administrative access"),
	ADMINISTRATOR_REQUIRED("Import must leave at least one administrator");

	private final String message;

	UserImportIssueCode(String message) {
		this.message = message;
	}

	public String message() {
		return message;
	}
}
