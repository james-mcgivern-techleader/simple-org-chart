package com.jm.simpleorgchart.user;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;

public record UserResponse(
		UUID id,
		String fullName,
		String email,
		UUID positionId,
		List<UserRole> roles,
		String supplierName) {

	static UserResponse from(User user) {
		return new UserResponse(
				user.getId(), user.getFullName(), user.getEmail().value(), user.getPositionId(),
				user.getRoles().stream().sorted(Comparator.comparing(UserRole::name)).toList(),
				user.getSupplierName());
	}
}
