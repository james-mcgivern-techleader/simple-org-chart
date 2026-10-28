package com.jm.simpleorgchart.userimport;

public record ProposedTeam(
		TeamImportReference.Proposed reference,
		String name,
		String colour,
		long sourceRecord) {
}
