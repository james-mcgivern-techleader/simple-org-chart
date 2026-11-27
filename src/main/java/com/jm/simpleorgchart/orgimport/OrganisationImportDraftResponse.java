package com.jm.simpleorgchart.orgimport;

import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonIgnore;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "OrganisationImportDraftResponse")
public record OrganisationImportDraftResponse(
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
		@JsonIgnore String etag,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) OrganisationExistingEmailStrategy existingEmailStrategy,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") long capturedOrganisationRevision,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<OrganisationImportIssue> issues,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<TeamColourConflict> teamColourConflicts,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<TeamColourDecision> teamColourDecisions,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean resolutionsComplete) {
	public OrganisationImportDraftResponse {
		issues = List.copyOf(issues);
		teamColourConflicts = List.copyOf(teamColourConflicts);
		teamColourDecisions = List.copyOf(teamColourDecisions);
	}
}
