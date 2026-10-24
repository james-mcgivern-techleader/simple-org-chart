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
		UUID jobRoleId,
		List<UserRole> roles,
		String supplierName) {

	static UserResponse from(User user) {
		return new UserResponse(
				user.getId(),
				user.getFullName(),
				user.getEmail().value(),
				user.getManagerId(),
				user.getTeamId(),
				user.getJobRole() == null ? null : user.getJobRole().getId(),
				user.getRoles().stream().sorted(Comparator.comparing(UserRole::name)).toList(),
				user.getSupplierName());
	}
}
