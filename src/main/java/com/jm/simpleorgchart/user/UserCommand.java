package com.jm.simpleorgchart.user;

import java.util.Set;
import java.util.UUID;
import java.util.Objects;

public record UserCommand(
		String fullName,
		String email,
		UUID managerId,
		UUID teamId,
		UUID jobRoleId,
		String supplierName,
		Set<UserRole> roles) {

	public UserCommand {
		Objects.requireNonNull(jobRoleId, "Job role is required");
	}

	public UserCommand(
			String fullName,
			String email,
			UUID managerId,
			UUID teamId,
			UUID jobRoleId,
			Set<UserRole> roles) {
		this(fullName, email, managerId, teamId, jobRoleId, null, roles);
	}
}
