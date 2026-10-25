package com.jm.simpleorgchart.user;

public class ReportingCycleException extends RuntimeException {

	public ReportingCycleException() {
		super("Reporting line would create a cycle");
	}
}
