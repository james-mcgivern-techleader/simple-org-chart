package com.jm.simpleorgchart.userimport;

public class UserImportPreviewNotFoundException extends RuntimeException {

	public UserImportPreviewNotFoundException() {
		super("User import preview was not found");
	}
}
