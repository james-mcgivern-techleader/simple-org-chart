package com.jm.simpleorgchart.position;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** Structural picker identity; personal optionals and occupant IDs are deliberately absent. */
@Schema(name = "PositionOptionResponse")
public record PositionOptionResponse(
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) String fullName,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String jobRole,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) String team) { }
