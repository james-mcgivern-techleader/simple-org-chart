package com.jm.simpleorgchart.team;

import java.util.UUID;

public record TeamResponse(UUID id, String name, String colour) {

	static TeamResponse from(Team team) {
		return new TeamResponse(team.getId(), team.getName(), team.getColour());
	}
}
