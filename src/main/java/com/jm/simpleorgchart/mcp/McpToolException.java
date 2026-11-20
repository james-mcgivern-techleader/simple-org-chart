package com.jm.simpleorgchart.mcp;

/** Domain failure with a fixed safe message; never attach untrusted input or a parsing cause. */
public final class McpToolException extends RuntimeException {

	private final McpErrorCode code;

	public McpToolException(McpErrorCode code) {
		this(code, code.message());
	}

	private McpToolException(McpErrorCode code, String safeMessage) {
		super(safeMessage);
		this.code = code;
	}

	static McpToolException ambiguousTeamName() {
		return new McpToolException(McpErrorCode.INVALID_ARGUMENT, "The team name is ambiguous. Use teamId.");
	}

	public McpErrorCode code() {
		return code;
	}
}
