package com.jm.simpleorgchart.team;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "TeamResponse")
public record TeamResponse(
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, pattern = "^#[0-9a-fA-F]{6}$") String colour) {

	static TeamResponse from(Team team) {
		return new TeamResponse(team.getId(), team.getName(), team.getColour());
	}
}
