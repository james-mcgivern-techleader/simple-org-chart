package com.jm.simpleorgchart.setup;

public class SetupStepConflictException extends RuntimeException {

	public SetupStepConflictException(SetupStep expected, SetupStep actual) {
		super("Setup step must be " + expected + " but was " + actual);
	}
}
