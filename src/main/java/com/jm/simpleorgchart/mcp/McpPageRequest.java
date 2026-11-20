package com.jm.simpleorgchart.mcp;

public record McpPageRequest(int limit, String cursor) {

	public McpPageRequest {
		if (limit < 1 || limit > 100) {
			throw new McpToolException(McpErrorCode.INVALID_ARGUMENT);
		}
	}

	public static McpPageRequest first(Integer limit) {
		return of(limit, null);
	}

	public static McpPageRequest of(Integer limit, String cursor) {
		return new McpPageRequest(limit == null ? 25 : limit, cursor);
	}

	@Override
	public String toString() {
		return "McpPageRequest[limit=" + limit + ", hasCursor=" + (cursor != null) + "]";
	}
}
