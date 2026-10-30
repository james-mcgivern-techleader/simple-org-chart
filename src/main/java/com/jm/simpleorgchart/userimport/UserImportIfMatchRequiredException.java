package com.jm.simpleorgchart.userimport;

public final class UserImportIfMatchRequiredException extends RuntimeException {

	public UserImportIfMatchRequiredException() {
		super("If-Match is required for user import confirmation");
	}
}
