package com.jm.simpleorgchart.orgimport;

public class OrganisationExportIncompleteProfilesException extends RuntimeException {

	private final int incompleteCount;

	public OrganisationExportIncompleteProfilesException(int incompleteCount) {
		super("Organisation export requires complete profiles");
		if (incompleteCount < 1) {
			throw new IllegalArgumentException("Incomplete profile count must be positive");
		}
		this.incompleteCount = incompleteCount;
	}

	public int incompleteCount() {
		return incompleteCount;
	}
}
