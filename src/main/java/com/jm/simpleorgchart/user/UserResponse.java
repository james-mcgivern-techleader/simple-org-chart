package com.jm.simpleorgchart.user;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "UserResponse")
public record UserResponse(
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String fullName,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String email,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) UUID positionId,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<UserRole> roles,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) String supplierName) {

	static UserResponse from(User user) {
		return new UserResponse(
				user.getId(), user.getFullName(), user.getEmail().value(), user.getPositionId(),
				user.getRoles().stream().sorted(Comparator.comparing(UserRole::name)).toList(),
				user.getSupplierName());
	}
}
