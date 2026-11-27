package com.jm.simpleorgchart.team;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "TeamListResponse")
public record TeamListResponse(
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, pattern = "^#[0-9a-fA-F]{6}$") String colour,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") long teamSize) {

	static TeamListResponse from(TeamListItem item) {
		Team team = item.team();
		return new TeamListResponse(team.getId(), team.getName(), team.getColour(), item.teamSize());
	}
}
