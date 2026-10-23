package com.jm.simpleorgchart.user;

import java.util.UUID;

public record UserSearchResponse(
		UUID id,
		String fullName,
		String email,
		UUID jobRoleId,
		String jobRoleName) {

	static UserSearchResponse from(User user) {
		return new UserSearchResponse(
				user.getId(),
				user.getFullName(),
				user.getEmail().value(),
				user.getJobRole() == null ? null : user.getJobRole().getId(),
				user.getJobRole() == null ? null : user.getJobRole().getName());
	}
}
