package com.jm.simpleorgchart.mcp;

/** Domain failure with a fixed safe message; never attach untrusted input or a parsing cause. */
public final class McpToolException extends RuntimeException {

	private final McpErrorCode code;

	public McpToolException(McpErrorCode code) {
		super(code.message());
		this.code = code;
	}

	public McpErrorCode code() {
		return code;
	}
}
