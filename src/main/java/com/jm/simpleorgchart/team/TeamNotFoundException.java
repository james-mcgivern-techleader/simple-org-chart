package com.jm.simpleorgchart.team;

import java.util.UUID;

public class TeamNotFoundException extends RuntimeException {

	public TeamNotFoundException(UUID id) {
		super("Team not found: " + id);
	}
}
