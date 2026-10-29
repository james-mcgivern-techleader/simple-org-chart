package com.jm.simpleorgchart.userimport;

import java.util.Objects;

public record RevisionedUserImportSnapshot(long organisationRevision, UserImportSnapshot snapshot) {

	public RevisionedUserImportSnapshot {
		if (organisationRevision < 0) {
			throw new IllegalArgumentException("Organisation revision must not be negative");
		}
		snapshot = Objects.requireNonNull(snapshot, "Snapshot is required");
	}
}
