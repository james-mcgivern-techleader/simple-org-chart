package com.jm.simpleorgchart.userimport;

public class UserImportPreviewChangedException extends RuntimeException {

	public UserImportPreviewChangedException() {
		super("User import preview changed during revalidation");
	}
}
