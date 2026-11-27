package com.jm.simpleorgchart.jobrole;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "JobRoleResponse")
public record JobRoleResponse(
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name) {

	static JobRoleResponse from(JobRole role) {
		return new JobRoleResponse(role.getId(), role.getName());
	}
}
