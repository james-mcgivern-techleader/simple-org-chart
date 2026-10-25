package com.jm.simpleorgchart.setup;

import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record SetupResponse(SetupAccess access, SetupStep step, UUID jobRoleId, UUID teamId) {

	public static SetupResponse from(SetupStatus status) {
		return new SetupResponse(status.access(), status.step(), status.jobRoleId(), status.teamId());
	}
}
