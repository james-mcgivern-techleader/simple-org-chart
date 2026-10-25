package com.jm.simpleorgchart.team;

import java.util.UUID;

public class TeamInUseException extends RuntimeException {

	public TeamInUseException(UUID id) {
		super("Team " + id + " is assigned to one or more users");
	}
}
