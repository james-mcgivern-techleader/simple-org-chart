package com.jm.simpleorgchart.team;

import java.util.Objects;

public record TeamListItem(Team team, long teamSize) {

	public TeamListItem {
		Objects.requireNonNull(team, "Team is required");
		if (teamSize < 0) {
			throw new IllegalArgumentException("Team size must not be negative");
		}
	}
}
