package com.jm.simpleorgchart.orgimport;

import java.util.Objects;
import java.util.UUID;

/** Session type placeholder; preview evaluation and representation are introduced separately. */
public record StoredOrganisationImportPreview(UUID id, UUID actorId) implements StoredOrganisationImportWorkflow {
	public StoredOrganisationImportPreview {
		Objects.requireNonNull(id, "Preview ID is required");
		Objects.requireNonNull(actorId, "Actor ID is required");
	}
}
