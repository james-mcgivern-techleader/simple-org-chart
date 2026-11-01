package com.jm.simpleorgchart.userimport;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

final class UserImportCatalogueReviewFactory {

	UserImportCatalogueReview create(
			ResolvedImportCatalogues catalogues,
			List<UserImportRowResult> rows) {
		Objects.requireNonNull(catalogues, "Resolved catalogues are required");
		Objects.requireNonNull(rows, "Preview rows are required");
		Set<Long> applicableRecords = new HashSet<>();
		for (UserImportRowResult row : rows) {
			if (row.action() == UserImportRowAction.CREATE || row.action() == UserImportRowAction.REPLACE) {
				applicableRecords.add(row.recordNumber());
			}
		}
		Map<TeamImportReference.Proposed, Integer> teamReferences = new HashMap<>();
		Map<JobRoleImportReference.Proposed, Integer> jobRoleReferences = new HashMap<>();
		for (ResolvedImportCandidate candidate : catalogues.candidates()) {
			if (!applicableRecords.contains(candidate.recordNumber())) {
				continue;
			}
			if (candidate.team() instanceof TeamImportReference.Proposed proposedTeam) {
				teamReferences.merge(proposedTeam, 1, Integer::sum);
			}
			if (candidate.jobRole() instanceof JobRoleImportReference.Proposed proposedJobRole) {
				jobRoleReferences.merge(proposedJobRole, 1, Integer::sum);
			}
		}
		List<UserImportTeamReview> teams = catalogues.proposedTeams().stream()
				.map(team -> new UserImportTeamReview(
						team.name(), team.colour(), teamReferences.getOrDefault(team.reference(), 0)))
				.toList();
		List<UserImportJobRoleReview> jobRoles = catalogues.proposedJobRoles().stream()
				.map(jobRole -> new UserImportJobRoleReview(
						jobRole.name(), jobRoleReferences.getOrDefault(jobRole.reference(), 0)))
				.toList();
		return new UserImportCatalogueReview(teams, jobRoles);
	}
}

record UserImportCatalogueReview(
		List<UserImportTeamReview> newTeams,
		List<UserImportJobRoleReview> newJobRoles) {

	UserImportCatalogueReview {
		newTeams = List.copyOf(Objects.requireNonNull(newTeams, "New team reviews are required"));
		newJobRoles = List.copyOf(Objects.requireNonNull(newJobRoles, "New job role reviews are required"));
	}
}

record UserImportTeamReview(String name, String colour, int referencedRowCount) {

	UserImportTeamReview {
		Objects.requireNonNull(name, "Team name is required");
		Objects.requireNonNull(colour, "Team colour is required");
		if (referencedRowCount < 0) {
			throw new IllegalArgumentException("Referenced row count must not be negative");
		}
	}
}

record UserImportJobRoleReview(String name, int referencedRowCount) {

	UserImportJobRoleReview {
		Objects.requireNonNull(name, "Job role name is required");
		if (referencedRowCount < 0) {
			throw new IllegalArgumentException("Referenced row count must not be negative");
		}
	}
}
