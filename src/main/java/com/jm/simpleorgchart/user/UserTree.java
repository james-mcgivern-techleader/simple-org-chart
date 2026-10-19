package com.jm.simpleorgchart.user;

import java.util.List;

public record UserTree(User user, List<UserTree> reports) {

	public UserTree {
		reports = List.copyOf(reports);
	}
}
