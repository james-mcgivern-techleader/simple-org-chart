package com.jm.simpleorgchart.userimport;

public record ProposedPosition(PositionImportReference reference, Long sourceRecord,
		PositionImportReference manager, TeamImportReference team, JobRoleImportReference jobRole) {
}
