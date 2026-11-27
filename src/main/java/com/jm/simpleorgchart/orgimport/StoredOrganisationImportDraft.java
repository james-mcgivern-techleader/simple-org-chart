package com.jm.simpleorgchart.orgimport;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import com.jm.simpleorgchart.importworkflow.ImportDraftState;

public record StoredOrganisationImportDraft(
		UUID id,
		UUID actorId,
		OrganisationDocumentV1 document,
		OrganisationExistingEmailStrategy existingEmailStrategy,
		RevisionedOrganisationDataSnapshot snapshot,
		List<OrganisationImportIssue> issues,
		List<TeamColourConflict> teamColourConflicts,
		Map<String, TeamColourDecision> teamColourDecisions,
		long version) implements StoredOrganisationImportWorkflow, ImportDraftState {
	public StoredOrganisationImportDraft {
		Objects.requireNonNull(id, "Draft ID is required");
		Objects.requireNonNull(actorId, "Actor ID is required");
		Objects.requireNonNull(document, "Parsed document is required");
		Objects.requireNonNull(existingEmailStrategy, "Existing email strategy is required");
		Objects.requireNonNull(snapshot, "Snapshot is required");
		issues = List.copyOf(issues);
		teamColourConflicts = List.copyOf(teamColourConflicts);
		teamColourDecisions = Map.copyOf(teamColourDecisions);
		if (version < 0) throw new IllegalArgumentException("Draft version must not be negative");
		for (var entry : teamColourDecisions.entrySet()) {
			if (!entry.getKey().equals(OrganisationDocumentValidator.normalizedKey(entry.getValue().teamName()))
					|| teamColourConflicts.stream().noneMatch(entry.getValue()::matches)) {
				throw new IllegalArgumentException("Team colour decision must match a captured conflict");
			}
		}
	}
}
