package com.jm.simpleorgchart.orgimport;

public final class OrganisationImportIfMatchRequiredException extends RuntimeException {
	public OrganisationImportIfMatchRequiredException() { super("If-Match is required"); }
}
