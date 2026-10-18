package com.jm.simpleorgchart.user;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;

public record UserResponse(
		UUID id,
		String fullName,
		String email,
		UUID managerId,
		UUID teamId,
		String jobRole,
		List<UserRole> roles) {

	static UserResponse from(User user) {
		return new UserResponse(
				user.getId(),
				user.getFullName(),
				user.getEmail().value(),
				user.getManagerId(),
				user.getTeamId(),
				user.getJobRole(),
				user.getRoles().stream().sorted(Comparator.comparing(UserRole::name)).toList());
	}
}
