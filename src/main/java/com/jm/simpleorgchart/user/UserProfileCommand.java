package com.jm.simpleorgchart.user;

import java.util.UUID;

public record UserProfileCommand(
		String fullName,
		UUID managerId,
		UUID teamId,
		UUID jobRoleId) {
}
