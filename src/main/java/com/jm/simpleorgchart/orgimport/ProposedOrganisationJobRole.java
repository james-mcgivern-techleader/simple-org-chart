package com.jm.simpleorgchart.orgimport;

import java.util.Objects;

/** A safe job-role effect identified by an existing ID or portable proposed key. */
public record ProposedOrganisationJobRole(
		OrganisationImportReference reference,
		String name,
		int sourceIndex) {

	public ProposedOrganisationJobRole {
		reference = Objects.requireNonNull(reference, "Job role reference is required");
		name = Objects.requireNonNull(name, "Job role name is required");
		if (sourceIndex < 0) {
			throw new IllegalArgumentException("Job role source index must not be negative");
		}
	}
}
