package com.jm.simpleorgchart.userimport;

import java.util.Objects;
import java.util.UUID;

import com.jm.simpleorgchart.importworkflow.ImportDraftState;

public record StoredUserImportDraft(
		UUID id,
		UUID actorId,
		ParsedImportSource source,
		UserImportDraftSettings settings,
		long version) implements StoredUserImportWorkflow, ImportDraftState {

	public StoredUserImportDraft {
		Objects.requireNonNull(id, "Draft ID is required");
		Objects.requireNonNull(actorId, "Actor ID is required");
		Objects.requireNonNull(source, "Parsed source is required");
		Objects.requireNonNull(settings, "Draft settings are required");
		if (version < 0) {
			throw new IllegalArgumentException("Draft version must not be negative");
		}
	}
}
