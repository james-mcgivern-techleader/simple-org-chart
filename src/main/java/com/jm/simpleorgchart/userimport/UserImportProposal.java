package com.jm.simpleorgchart.userimport;

import java.util.List;
import java.util.Objects;

public record UserImportProposal(
		ProposedOrganisation organisation,
		List<ProposedJobRole> newJobRoles,
		List<ProposedTeam> newTeams,
		List<ProposedUser> newUsers,
		List<ProposedUser> replacements) {

	public UserImportProposal {
		Objects.requireNonNull(organisation, "Organisation is required");
		newJobRoles = List.copyOf(newJobRoles);
		newTeams = List.copyOf(newTeams);
		newUsers = List.copyOf(newUsers);
		replacements = List.copyOf(replacements);
	}
}
