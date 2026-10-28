package com.jm.simpleorgchart.userimport;

import java.util.List;

record ProcessedImportRows(List<ImportCandidate> candidates, List<UserImportIssue> issues) {

	ProcessedImportRows {
		candidates = List.copyOf(candidates);
		issues = List.copyOf(issues);
	}
}
