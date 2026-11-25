package com.jm.simpleorgchart.position;

import java.util.Objects;
import java.util.UUID;

public record PositionCommand(UUID managerPositionId, UUID teamId, UUID jobRoleId) {

	public PositionCommand {
		Objects.requireNonNull(jobRoleId, "Job role is required");
	}
}
