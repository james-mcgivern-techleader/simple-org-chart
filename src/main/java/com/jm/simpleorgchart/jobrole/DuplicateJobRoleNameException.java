package com.jm.simpleorgchart.jobrole;

public class DuplicateJobRoleNameException extends RuntimeException {

	public DuplicateJobRoleNameException(String name) {
		super("Job role name is already in use: " + name);
	}
}
