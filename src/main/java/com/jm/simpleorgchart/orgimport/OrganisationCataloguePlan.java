package com.jm.simpleorgchart.orgimport;

import java.util.List;
import java.util.Objects;

/** Immutable, side-effect-free catalogue merge result for a parsed document and one snapshot. */
public record OrganisationCataloguePlan(
		List<ProposedOrganisationTeam> teamsToCreate,
		List<ProposedOrganisationTeam> reusedTeams,
		List<ProposedOrganisationTeam> teamColourUpdates,
		List<TeamColourConflict> teamColourConflicts,
		List<ProposedOrganisationJobRole> jobRolesToCreate,
		List<ProposedOrganisationJobRole> reusedJobRoles,
		List<OrganisationImportIssue> issues) {

	public OrganisationCataloguePlan {
		teamsToCreate = immutable(teamsToCreate, "Teams to create are required");
		reusedTeams = immutable(reusedTeams, "Reused teams are required");
		teamColourUpdates = immutable(teamColourUpdates, "Team colour updates are required");
		teamColourConflicts = immutable(teamColourConflicts, "Team colour conflicts are required");
		jobRolesToCreate = immutable(jobRolesToCreate, "Job roles to create are required");
		reusedJobRoles = immutable(reusedJobRoles, "Reused job roles are required");
		issues = immutable(issues, "Catalogue issues are required");
	}

	private static <T> List<T> immutable(List<T> values, String message) {
		return List.copyOf(Objects.requireNonNull(values, message));
	}
}
