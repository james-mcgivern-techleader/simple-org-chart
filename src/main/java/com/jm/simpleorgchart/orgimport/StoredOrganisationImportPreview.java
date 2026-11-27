package com.jm.simpleorgchart.orgimport;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import com.jm.simpleorgchart.importworkflow.ImportPreviewState;

/** Immutable evaluation and the typed source needed for explicit regeneration. */
public record StoredOrganisationImportPreview(UUID id, UUID actorId, OrganisationDocumentV1 document,
		OrganisationExistingEmailStrategy existingEmailStrategy, RevisionedOrganisationDataSnapshot snapshot,
		Map<String, TeamColourDecision> teamColourDecisions, OrganisationImportEvaluation evaluation,
		boolean confirmed) implements StoredOrganisationImportWorkflow, ImportPreviewState {
	public StoredOrganisationImportPreview {
		Objects.requireNonNull(id, "Preview ID is required");
		Objects.requireNonNull(actorId, "Actor ID is required");
		Objects.requireNonNull(document, "Document is required");
		Objects.requireNonNull(existingEmailStrategy, "Strategy is required");
		Objects.requireNonNull(snapshot, "Snapshot is required");
		Objects.requireNonNull(evaluation, "Evaluation is required");
		teamColourDecisions = Map.copyOf(teamColourDecisions);
	}
}
