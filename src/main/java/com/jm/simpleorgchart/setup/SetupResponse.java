package com.jm.simpleorgchart.setup;

import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonInclude;

import io.swagger.v3.oas.annotations.media.Schema;

@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(name = "SetupResponse")
public record SetupResponse(
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) SetupAccess access,
		@Schema(requiredMode = Schema.RequiredMode.NOT_REQUIRED) SetupStep step,
		@Schema(requiredMode = Schema.RequiredMode.NOT_REQUIRED) UUID jobRoleId,
		@Schema(requiredMode = Schema.RequiredMode.NOT_REQUIRED) UUID teamId) {

	public static SetupResponse from(SetupStatus status) {
		return new SetupResponse(status.access(), status.step(), status.jobRoleId(), status.teamId());
	}
}
