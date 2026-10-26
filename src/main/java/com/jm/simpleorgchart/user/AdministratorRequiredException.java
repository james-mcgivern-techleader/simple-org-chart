package com.jm.simpleorgchart.user;

public class AdministratorRequiredException extends RuntimeException {

	public AdministratorRequiredException() {
		super("Another administrator must be assigned before removing this administrator");
	}
}
