package com.jm.simpleorgchart.userimport;

public record ProposedJobRole(
		JobRoleImportReference.Proposed reference,
		String name,
		long sourceRecord) {
}
