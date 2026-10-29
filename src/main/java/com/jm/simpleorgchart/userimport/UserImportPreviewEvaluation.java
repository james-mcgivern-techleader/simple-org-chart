package com.jm.simpleorgchart.userimport;

import static java.util.Comparator.comparingLong;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

public record UserImportPreviewEvaluation(
		List<UserImportRowResult> rows,
		List<UserImportIssue> issues,
		List<ProposedTeam> newTeams,
		List<ProposedJobRole> newJobRoles,
		Optional<UserImportProposal> proposal) {

	public UserImportPreviewEvaluation {
		rows = rows.stream().sorted(comparingLong(UserImportRowResult::recordNumber)).toList();
		issues = issues.stream().sorted(UserImportIssue.ORDER).toList();
		newTeams = List.copyOf(newTeams);
		newJobRoles = List.copyOf(newJobRoles);
		proposal = Objects.requireNonNull(proposal, "Proposal is required");
	}

	public boolean valid() {
		return proposal.isPresent();
	}
}
