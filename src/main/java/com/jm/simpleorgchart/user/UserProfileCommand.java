package com.jm.simpleorgchart.user;

import java.util.UUID;
import java.util.Objects;

public record UserProfileCommand(
		String fullName,
		UUID managerPositionId,
		UUID teamId,
		UUID jobRoleId,
		String supplierName) {

	public UserProfileCommand {
		Objects.requireNonNull(jobRoleId, "Job role is required");
	}

	public UserProfileCommand(String fullName, UUID managerPositionId, UUID teamId, UUID jobRoleId) {
		this(fullName, managerPositionId, teamId, jobRoleId, null);
	}
}
