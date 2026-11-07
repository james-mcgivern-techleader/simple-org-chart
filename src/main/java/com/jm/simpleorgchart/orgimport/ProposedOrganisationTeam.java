package com.jm.simpleorgchart.orgimport;

import java.util.Objects;

/** A safe team effect identified by an existing ID or portable proposed key. */
public record ProposedOrganisationTeam(
		OrganisationImportReference reference,
		String name,
		String colour,
		int sourceIndex) {

	public ProposedOrganisationTeam {
		reference = Objects.requireNonNull(reference, "Team reference is required");
		name = Objects.requireNonNull(name, "Team name is required");
		colour = Objects.requireNonNull(colour, "Team colour is required");
		if (sourceIndex < 0) {
			throw new IllegalArgumentException("Team source index must not be negative");
		}
	}
}
