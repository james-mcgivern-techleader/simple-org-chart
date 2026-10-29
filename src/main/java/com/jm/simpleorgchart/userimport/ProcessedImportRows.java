package com.jm.simpleorgchart.userimport;

import java.util.List;

record ProcessedImportRows(
		List<ProcessedImportRow> rows,
		List<ImportCandidate> candidates,
		List<UserImportIssue> issues) {

	ProcessedImportRows {
		rows = List.copyOf(rows);
		candidates = List.copyOf(candidates);
		issues = List.copyOf(issues);
	}
}
