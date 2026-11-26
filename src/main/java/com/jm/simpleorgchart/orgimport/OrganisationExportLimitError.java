package com.jm.simpleorgchart.orgimport;

public record OrganisationExportLimitError(
		int status, String code, String message, String path, int people, int teams, int jobRoles, int positions) {
}
