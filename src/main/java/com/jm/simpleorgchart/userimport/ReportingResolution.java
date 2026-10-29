package com.jm.simpleorgchart.userimport;

import java.util.List;

sealed interface ReportingResolution {

	record Resolved(ProposedOrganisation organisation) implements ReportingResolution {
	}

	record Rejected(ProposedOrganisation organisation, List<UserImportIssue> issues) implements ReportingResolution {
		public Rejected {
			issues = issues.stream().sorted(UserImportIssue.ORDER).toList();
		}
	}
}
