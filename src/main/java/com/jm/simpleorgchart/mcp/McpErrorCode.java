package com.jm.simpleorgchart.mcp;

public enum McpErrorCode {
	INVALID_ARGUMENT("The supplied arguments are invalid."),
	PERSON_NOT_FOUND("The requested person was not found."),
	TEAM_NOT_FOUND("The requested team was not found."),
	INVALID_CURSOR("The cursor is invalid or expired. Restart from the first page."),
	STALE_CURSOR("The organisation has changed. Restart from the first page."),
	INSTALLATION_NOT_READY("Installation setup is not complete."),
	ORGANISATION_STRUCTURE_INVALID("The organisation structure is invalid."),
	RESULT_LIMIT_EXCEEDED("The result exceeds the supported limit.");

	private final String message;

	McpErrorCode(String message) {
		this.message = message;
	}

	public String message() {
		return message;
	}
}
