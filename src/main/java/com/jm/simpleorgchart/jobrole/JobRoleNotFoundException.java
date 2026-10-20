package com.jm.simpleorgchart.jobrole;

import java.util.UUID;

public class JobRoleNotFoundException extends RuntimeException {

	public JobRoleNotFoundException(UUID id) {
		super("Job role not found: " + id);
	}
}
