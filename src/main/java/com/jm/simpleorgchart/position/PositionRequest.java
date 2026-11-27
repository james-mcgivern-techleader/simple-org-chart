package com.jm.simpleorgchart.position;

import java.util.UUID;

import jakarta.validation.constraints.NotNull;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import io.swagger.v3.oas.annotations.media.Schema;

@JsonIgnoreProperties(ignoreUnknown = false)
@Schema(name = "PositionRequest")
public record PositionRequest(
		@Schema(requiredMode = Schema.RequiredMode.NOT_REQUIRED, nullable = true) UUID managerPositionId,
		@Schema(requiredMode = Schema.RequiredMode.NOT_REQUIRED, nullable = true) UUID teamId,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) @NotNull UUID jobRoleId) {

	@JsonAnySetter
	public void rejectUnknownField(String field, Object value) {
		throw new IllegalArgumentException("Unknown position field: " + field);
	}

	PositionCommand toCommand() {
		return new PositionCommand(managerPositionId, teamId, jobRoleId);
	}
}
