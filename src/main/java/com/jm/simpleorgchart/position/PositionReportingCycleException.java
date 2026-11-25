package com.jm.simpleorgchart.position;

public class PositionReportingCycleException extends RuntimeException {

	public PositionReportingCycleException() {
		super("Position reporting line would create a cycle");
	}
}
