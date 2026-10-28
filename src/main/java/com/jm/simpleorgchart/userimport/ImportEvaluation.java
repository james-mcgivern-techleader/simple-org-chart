package com.jm.simpleorgchart.userimport;

import java.util.List;
import java.util.Objects;

public sealed interface ImportEvaluation {

	record Accepted(UserImportProposal proposal) implements ImportEvaluation {
		public Accepted {
			Objects.requireNonNull(proposal, "Proposal is required");
		}
	}

	record Rejected(List<UserImportIssue> issues) implements ImportEvaluation {
		public Rejected {
			if (issues.isEmpty()) {
				throw new IllegalArgumentException("A rejection must contain issues");
			}
			issues = issues.stream().sorted(UserImportIssue.ORDER).toList();
		}
	}
}
