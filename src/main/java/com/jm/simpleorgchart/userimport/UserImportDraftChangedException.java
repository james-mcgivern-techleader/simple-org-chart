package com.jm.simpleorgchart.userimport;

public final class UserImportDraftChangedException extends RuntimeException {

	public UserImportDraftChangedException() {
		super("User import draft changed during update");
	}
}
