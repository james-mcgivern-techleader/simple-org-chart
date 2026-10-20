package com.jm.simpleorgchart.jobrole;

import java.util.UUID;

public class JobRoleInUseException extends RuntimeException {

	public JobRoleInUseException(UUID id) {
		super("Job role " + id + " is assigned to one or more users");
	}
}
