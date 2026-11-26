package com.jm.simpleorgchart.mcp;

import java.util.List;

/**
 * Integrity flags apply to the entire read; callers must reject it before exposing any people.
 * A vacant manager position is a valid end to the people chain; danglingManager means the
 * referenced manager position itself is missing.
 */
public record McpReportingChainRead(List<McpPersonView> people, boolean cycleDetected,
		boolean danglingManager, boolean limitExceeded) {
	public McpReportingChainRead {
		people = List.copyOf(people);
	}
}
