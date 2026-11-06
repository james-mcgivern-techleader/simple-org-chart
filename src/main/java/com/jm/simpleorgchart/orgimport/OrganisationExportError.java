package com.jm.simpleorgchart.orgimport;

public record OrganisationExportError(
		int status,
		String code,
		String message,
		String path,
		int incompleteProfiles) {
}
