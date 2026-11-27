package com.jm.simpleorgchart.position;

import java.util.UUID;

import jakarta.validation.constraints.NotNull;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import io.swagger.v3.oas.annotations.media.Schema;

@JsonIgnoreProperties(ignoreUnknown = false)
@Schema(name = "PositionOccupantRequest")
public record PositionOccupantRequest(
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) @NotNull UUID userId) {

	@JsonAnySetter
	public void rejectUnknownField(String field, Object value) {
		throw new IllegalArgumentException("Unknown position occupant field: " + field);
	}
}
