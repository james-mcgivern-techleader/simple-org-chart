package com.jm.simpleorgchart.orgimport;

import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonIgnore;

public record OrganisationImportDraftResponse(
		UUID id,
		@JsonIgnore String etag,
		OrganisationExistingEmailStrategy existingEmailStrategy,
		long capturedOrganisationRevision,
		List<OrganisationImportIssue> issues,
		List<TeamColourConflict> teamColourConflicts,
		List<TeamColourDecision> teamColourDecisions,
		boolean resolutionsComplete) {
	public OrganisationImportDraftResponse {
		issues = List.copyOf(issues);
		teamColourConflicts = List.copyOf(teamColourConflicts);
		teamColourDecisions = List.copyOf(teamColourDecisions);
	}
}
