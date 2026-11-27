package com.jm.simpleorgchart.user;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "UserSearchResponse")
public record UserSearchResponse(
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String fullName,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String email,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) UUID positionId) {

	static UserSearchResponse from(User user) {
		return new UserSearchResponse(
				user.getId(), user.getFullName(), user.getEmail().value(), user.getPositionId());
	}
}
