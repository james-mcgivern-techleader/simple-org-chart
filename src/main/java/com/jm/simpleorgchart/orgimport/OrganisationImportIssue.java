package com.jm.simpleorgchart.orgimport;

import java.util.Objects;

/** A parser or later validation issue that never incorporates untrusted source content. */
public record OrganisationImportIssue(OrganisationImportIssueCode code, String location, String message) {

	public OrganisationImportIssue {
		code = Objects.requireNonNull(code, "Issue code is required");
		message = code.message();
	}

	public OrganisationImportIssue(OrganisationImportIssueCode code, String location) {
		this(code, location, null);
	}
}
