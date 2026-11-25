package com.jm.simpleorgchart.position;

import java.util.UUID;

record PositionListItem(
		UUID id,
		UUID managerPositionId,
		UUID teamId,
		UUID jobRoleId,
		Occupant occupant) {

	record Occupant(UUID id, String fullName, String email) {
	}
}
