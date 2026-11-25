package com.jm.simpleorgchart.user;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import com.jm.simpleorgchart.position.Position;

public record UserProfileResponse(
		UUID id,
		String fullName,
		String email,
		UUID positionId,
		UUID managerPositionId,
		UUID teamId,
		UUID jobRoleId,
		List<UserRole> roles,
		String supplierName) {

	static UserProfileResponse from(User user, Position position) {
		return new UserProfileResponse(
				user.getId(), user.getFullName(), user.getEmail().value(),
				position == null ? null : position.getId(),
				position == null ? null : position.getManagerPositionId(),
				position == null ? null : position.getTeamId(),
				position == null ? null : position.getJobRole().getId(),
				user.getRoles().stream().sorted(Comparator.comparing(UserRole::name)).toList(),
				user.getSupplierName());
	}
}
