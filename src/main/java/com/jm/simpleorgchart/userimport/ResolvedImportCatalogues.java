package com.jm.simpleorgchart.userimport;

import java.util.List;

record ResolvedImportCatalogues(
		List<ResolvedImportCandidate> candidates,
		List<ProposedTeam> proposedTeams,
		List<ProposedJobRole> proposedJobRoles) {

	ResolvedImportCatalogues {
		candidates = List.copyOf(candidates);
		proposedTeams = List.copyOf(proposedTeams);
		proposedJobRoles = List.copyOf(proposedJobRoles);
	}
}
