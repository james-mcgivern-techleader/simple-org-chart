package com.jm.simpleorgchart.user;

import java.util.List;

public record UserListPage(
		List<User> users,
		int page,
		int size,
		long totalElements,
		int totalPages) {

	public UserListPage {
		users = List.copyOf(users);
	}
}
