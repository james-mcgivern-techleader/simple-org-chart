package com.jm.simpleorgchart.orgimport;

import java.util.List;
import java.util.UUID;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.jm.simpleorgchart.orgimport.OrganisationImportReviewFactory.CatalogueRow;
import com.jm.simpleorgchart.orgimport.OrganisationImportReviewFactory.PersonRow;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "OrganisationImportPreviewResponse")
public record OrganisationImportPreviewResponse(
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
		@JsonIgnore String etag,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean valid,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean stale,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean confirmable,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean confirmed,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") long capturedOrganisationRevision,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") long currentOrganisationRevision,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<OrganisationImportIssue> issues,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) Catalogues catalogues,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<PersonRow> people,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<OrganisationImportReviewFactory.PositionRow> positions,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) Summary summary) {
	public OrganisationImportPreviewResponse { issues = List.copyOf(issues); people = List.copyOf(people); positions = List.copyOf(positions); }
	@Schema(name = "OrganisationImportPreviewCatalogues")
	public record Catalogues(
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<CatalogueRow> newTeams,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<CatalogueRow> recolouredTeams,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<CatalogueRow> reusedTeams,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<CatalogueRow> newJobRoles,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<CatalogueRow> reusedJobRoles) {
		public Catalogues {
			newTeams = List.copyOf(newTeams); recolouredTeams = List.copyOf(recolouredTeams); reusedTeams = List.copyOf(reusedTeams);
			newJobRoles = List.copyOf(newJobRoles); reusedJobRoles = List.copyOf(reusedJobRoles);
		}
	}
	@Schema(name = "OrganisationImportPreviewSummary")
	public record Summary(
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") int declaredPeople,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") int declaredTeams,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") int declaredJobRoles,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") long createdPeople,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") long replacedPeople,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") long noChangePeople,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") long skippedPeople,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") long invalidPeople,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") long newTeams,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") long recolouredTeams,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") long reusedTeams,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") long newJobRoles,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") long reusedJobRoles,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") long proposedAdministratorCount,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") int declaredPositions,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") long createdPositions,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") long updatedPositions,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") long noChangePositions,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") long invalidPositions,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") long occupancyChanges,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") long vacantPositions) { }
}
