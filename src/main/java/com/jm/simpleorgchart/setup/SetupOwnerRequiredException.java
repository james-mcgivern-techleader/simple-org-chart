package com.jm.simpleorgchart.setup;

public class SetupOwnerRequiredException extends RuntimeException {

	public SetupOwnerRequiredException() {
		super("The setup owner is required");
	}
}
