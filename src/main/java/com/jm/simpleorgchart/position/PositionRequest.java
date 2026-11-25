package com.jm.simpleorgchart.position;

import java.util.UUID;

import jakarta.validation.constraints.NotNull;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = false)
public record PositionRequest(UUID managerPositionId, UUID teamId, @NotNull UUID jobRoleId) {

	@JsonAnySetter
	public void rejectUnknownField(String field, Object value) {
		throw new IllegalArgumentException("Unknown position field: " + field);
	}

	PositionCommand toCommand() {
		return new PositionCommand(managerPositionId, teamId, jobRoleId);
	}
}
