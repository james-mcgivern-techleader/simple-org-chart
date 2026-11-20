package com.jm.simpleorgchart.mcp;

import java.util.UUID;
import java.util.regex.Pattern;

/** Subject fingerprints are lowercase hexadecimal SHA-256 of the caller's normalized subject. */
public record McpCursor(String tool, String subjectFingerprint, int limit, long revision, OrderingKey orderingKey) {

	private static final Pattern FINGERPRINT = Pattern.compile("[0-9a-f]{64}");

	public McpCursor {
		if (tool == null || tool.isBlank() || subjectFingerprint == null
				|| !FINGERPRINT.matcher(subjectFingerprint).matches() || limit < 1 || limit > 100
				|| revision < 0 || orderingKey == null) {
			throw new McpToolException(McpErrorCode.INVALID_ARGUMENT);
		}
	}

	@Override
	public String toString() {
		return "McpCursor[redacted]";
	}

	public record OrderingKey(String primaryFolded, String secondary, UUID id) {
		public OrderingKey {
			if (primaryFolded == null || secondary == null || id == null) {
				throw new McpToolException(McpErrorCode.INVALID_ARGUMENT);
			}
		}

		@Override
		public String toString() {
			return "OrderingKey[redacted]";
		}
	}
}
