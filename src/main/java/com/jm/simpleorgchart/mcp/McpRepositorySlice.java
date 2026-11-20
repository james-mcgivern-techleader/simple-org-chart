package com.jm.simpleorgchart.mcp;

import java.util.List;

/** Keys align with rows and preserve PostgreSQL case folding; callers must not derive them in Java. */
public record McpRepositorySlice<T>(List<T> rows, List<McpCursor.OrderingKey> orderingKeys) {
	public McpRepositorySlice {
		rows = List.copyOf(rows);
		orderingKeys = List.copyOf(orderingKeys);
		if (rows.size() != orderingKeys.size()) {
			throw new IllegalArgumentException("Each row requires an ordering key");
		}
	}
}
