package com.jm.simpleorgchart.userimport;

import static java.util.Comparator.comparingLong;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

public record UserImportPreviewEvaluation(
		List<UserImportRowResult> rows,
		List<UserImportIssue> issues,
		List<UserImportTeamReview> newTeams,
		List<UserImportJobRoleReview> newJobRoles,
		int proposedAdministratorCount,
		Optional<UserImportProposal> proposal) {

	public UserImportPreviewEvaluation {
		rows = rows.stream().sorted(comparingLong(UserImportRowResult::recordNumber)).toList();
		issues = issues.stream().sorted(UserImportIssue.ORDER).toList();
		newTeams = List.copyOf(newTeams);
		newJobRoles = List.copyOf(newJobRoles);
		if (proposedAdministratorCount < 0) {
			throw new IllegalArgumentException("Proposed administrator count must not be negative");
		}
		proposal = Objects.requireNonNull(proposal, "Proposal is required");
	}

	public boolean valid() {
		return proposal.isPresent();
	}
}
