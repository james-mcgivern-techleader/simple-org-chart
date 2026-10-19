package com.jm.simpleorgchart.team;

public class DuplicateTeamNameException extends RuntimeException {

	public DuplicateTeamNameException(String name) {
		super("Team name is already in use: " + name);
	}
}
