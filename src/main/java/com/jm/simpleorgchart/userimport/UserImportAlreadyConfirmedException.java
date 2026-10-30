package com.jm.simpleorgchart.userimport;

public final class UserImportAlreadyConfirmedException extends RuntimeException {

	public UserImportAlreadyConfirmedException() {
		super("User import preview is already confirmed");
	}
}
