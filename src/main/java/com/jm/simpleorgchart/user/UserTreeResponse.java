package com.jm.simpleorgchart.user;

import java.util.List;
import java.util.UUID;

public record UserTreeResponse(
		UUID id,
		String fullName,
		String email,
		UUID managerId,
		UUID teamId,
		String jobRole,
		List<UserRole> roles,
		List<UserTreeResponse> reports) {

	static UserTreeResponse from(UserTree tree) {
		UserResponse user = UserResponse.from(tree.user());
		return new UserTreeResponse(
				user.id(),
				user.fullName(),
				user.email(),
				user.managerId(),
				user.teamId(),
				user.jobRole(),
				user.roles(),
				tree.reports().stream().map(UserTreeResponse::from).toList());
	}
}
