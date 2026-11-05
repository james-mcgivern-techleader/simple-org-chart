package com.jm.simpleorgchart.team;

import java.util.UUID;

public record TeamListResponse(UUID id, String name, String colour, long teamSize) {

	static TeamListResponse from(TeamListItem item) {
		Team team = item.team();
		return new TeamListResponse(team.getId(), team.getName(), team.getColour(), item.teamSize());
	}
}
