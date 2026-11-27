package com.jm.simpleorgchart.importworkflow;

public enum ImportType {
	USERS("User import"),
	ORGANISATION("Organisation import");

	private final String displayName;

	ImportType(String displayName) {
		this.displayName = displayName;
	}

	String displayName() {
		return displayName;
	}
}
