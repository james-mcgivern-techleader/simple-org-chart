package com.jm.simpleorgchart.user;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "UserListResponse")
public record UserListResponse(
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<UserResponse> users,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") int page,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") int size,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") long totalElements,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") int totalPages) {

	static UserListResponse from(UserListPage page) {
		return new UserListResponse(
				page.users().stream().map(UserResponse::from).toList(),
				page.page(),
				page.size(),
				page.totalElements(),
				page.totalPages());
	}
}
