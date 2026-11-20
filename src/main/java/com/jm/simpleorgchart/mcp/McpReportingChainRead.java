package com.jm.simpleorgchart.mcp;

import java.util.List;

/** Integrity flags apply to the entire read; callers must reject it before exposing any people. */
public record McpReportingChainRead(List<McpPersonView> people, boolean cycleDetected,
		boolean danglingManager, boolean limitExceeded) {
	public McpReportingChainRead {
		people = List.copyOf(people);
	}
}
