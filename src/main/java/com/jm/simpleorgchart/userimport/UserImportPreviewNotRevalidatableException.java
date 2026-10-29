package com.jm.simpleorgchart.userimport;

public class UserImportPreviewNotRevalidatableException extends RuntimeException {

	public UserImportPreviewNotRevalidatableException() {
		super("User import preview cannot be revalidated; upload the file again");
	}
}
