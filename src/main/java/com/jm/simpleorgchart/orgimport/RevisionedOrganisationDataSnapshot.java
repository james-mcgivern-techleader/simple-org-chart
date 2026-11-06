package com.jm.simpleorgchart.orgimport;

import java.util.Objects;

public record RevisionedOrganisationDataSnapshot(long organisationRevision, OrganisationDataSnapshot snapshot) {

	public RevisionedOrganisationDataSnapshot {
		if (organisationRevision < 0) {
			throw new IllegalArgumentException("Organisation revision must not be negative");
		}
		snapshot = Objects.requireNonNull(snapshot, "Snapshot is required");
	}
}
