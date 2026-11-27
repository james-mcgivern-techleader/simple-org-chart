package com.jm.simpleorgchart.orgimport;

import java.util.List;
import java.util.UUID;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.jm.simpleorgchart.orgimport.OrganisationImportReviewFactory.CatalogueRow;
import com.jm.simpleorgchart.orgimport.OrganisationImportReviewFactory.PersonRow;

public record OrganisationImportPreviewResponse(UUID id, @JsonIgnore String etag, boolean valid, boolean stale,
		boolean confirmable, boolean confirmed, long capturedOrganisationRevision,
		long currentOrganisationRevision, List<OrganisationImportIssue> issues, Catalogues catalogues,
		List<PersonRow> people, List<OrganisationImportReviewFactory.PositionRow> positions, Summary summary) {
	public OrganisationImportPreviewResponse { issues = List.copyOf(issues); people = List.copyOf(people); positions = List.copyOf(positions); }
	public record Catalogues(List<CatalogueRow> newTeams, List<CatalogueRow> recolouredTeams, List<CatalogueRow> reusedTeams,
			List<CatalogueRow> newJobRoles, List<CatalogueRow> reusedJobRoles) {
		public Catalogues {
			newTeams = List.copyOf(newTeams); recolouredTeams = List.copyOf(recolouredTeams); reusedTeams = List.copyOf(reusedTeams);
			newJobRoles = List.copyOf(newJobRoles); reusedJobRoles = List.copyOf(reusedJobRoles);
		}
	}
	public record Summary(int declaredPeople, int declaredTeams, int declaredJobRoles, long createdPeople,
			long replacedPeople, long noChangePeople, long skippedPeople, long invalidPeople, long newTeams,
			long recolouredTeams, long reusedTeams, long newJobRoles, long reusedJobRoles, long proposedAdministratorCount, int declaredPositions, long createdPositions, long updatedPositions,
			long noChangePositions, long invalidPositions, long occupancyChanges, long vacantPositions) { }
}
