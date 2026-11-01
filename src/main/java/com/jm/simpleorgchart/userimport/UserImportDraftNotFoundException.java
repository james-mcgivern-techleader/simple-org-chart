package com.jm.simpleorgchart.userimport;

public final class UserImportDraftNotFoundException extends RuntimeException {

	public UserImportDraftNotFoundException() {
		super("User import draft was not found");
	}
}
