package com.jm.simpleorgchart.user;

import java.util.Set;
import java.util.UUID;

public record UserCommand(
		String fullName,
		String email,
		UUID managerId,
		UUID teamId,
		UUID jobRoleId,
		Set<UserRole> roles) {
}
