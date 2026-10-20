package com.jm.simpleorgchart.jobrole;

import java.util.UUID;

public record JobRoleResponse(UUID id, String name) {

	static JobRoleResponse from(JobRole role) {
		return new JobRoleResponse(role.getId(), role.getName());
	}
}
