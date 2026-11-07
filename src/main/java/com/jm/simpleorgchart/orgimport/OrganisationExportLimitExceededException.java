package com.jm.simpleorgchart.orgimport;

public final class OrganisationExportLimitExceededException extends RuntimeException {
	private final int people;
	private final int teams;
	private final int jobRoles;

	OrganisationExportLimitExceededException(OrganisationDataSnapshot snapshot) {
		super("Organisation export exceeds the portable JSON limits");
		people = snapshot.people().size();
		teams = snapshot.teams().size();
		jobRoles = snapshot.jobRoles().size();
	}

	public int people() { return people; }
	public int teams() { return teams; }
	public int jobRoles() { return jobRoles; }
}
