package com.jm.simpleorgchart.user;

import java.util.List;

public record UserListResponse(
		List<UserResponse> users,
		int page,
		int size,
		long totalElements,
		int totalPages) {

	static UserListResponse from(UserListPage page) {
		return new UserListResponse(
				page.users().stream().map(UserResponse::from).toList(),
				page.page(),
				page.size(),
				page.totalElements(),
				page.totalPages());
	}
}
