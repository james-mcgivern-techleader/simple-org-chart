package com.jm.simpleorgchart.mcp;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;

public record McpPage<T>(List<T> items, boolean hasMore,
		@JsonInclude(JsonInclude.Include.NON_NULL) String nextCursor) {
	public McpPage {
		items = List.copyOf(items);
	}
}
