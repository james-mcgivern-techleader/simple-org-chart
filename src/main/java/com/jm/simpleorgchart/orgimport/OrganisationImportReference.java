package com.jm.simpleorgchart.orgimport;

import java.util.Objects;
import java.util.UUID;

/** An internal existing UUID or a portable normalized key for a proposed catalogue entry. */
public sealed interface OrganisationImportReference permits OrganisationImportReference.Existing,
		OrganisationImportReference.Proposed {

	record Existing(UUID id) implements OrganisationImportReference {
		public Existing {
			id = Objects.requireNonNull(id, "Existing ID is required");
		}
	}

	record Proposed(String normalizedKey) implements OrganisationImportReference {
		public Proposed {
			normalizedKey = Objects.requireNonNull(normalizedKey, "Normalized key is required");
		}
	}
}
