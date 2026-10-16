package com.jm.simpleorgchart.user;

import java.util.UUID;

public record UserCommand(
		String fullName,
		String email,
		UUID managerId,
		UUID teamId,
		String role) {
}
