package com.jm.simpleorgchart.user;

import java.util.UUID;

public record UserResponse(
		UUID id,
		String fullName,
		String email,
		UUID managerId,
		UUID teamId,
		String role) {

	static UserResponse from(User user) {
		return new UserResponse(
				user.getId(),
				user.getFullName(),
				user.getEmail().value(),
				user.getManagerId(),
				user.getTeamId(),
				user.getRole());
	}
}
