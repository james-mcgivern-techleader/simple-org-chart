package com.jm.simpleorgchart.orgimport;

public final class OrganisationImportAlreadyConfirmedException extends RuntimeException {

	public OrganisationImportAlreadyConfirmedException() {
		super("Organisation import preview is already confirmed");
	}
}
