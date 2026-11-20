package com.jm.simpleorgchart.mcp;

import java.util.UUID;

/** Team names are normalized for whitespace, leaving case folding to PostgreSQL. */
public sealed interface McpTeamReference {

	static McpTeamReference of(String teamId, String teamName) {
		if ((teamId == null) == (teamName == null)) {
			throw new McpToolException(McpErrorCode.INVALID_ARGUMENT);
		}
		if (teamId == null) return new ByName(teamName);
		try {
			UUID id = UUID.fromString(teamId);
			if (!id.toString().equalsIgnoreCase(teamId)) throw new IllegalArgumentException();
			return new ById(id);
		}
		catch (IllegalArgumentException exception) {
			throw new McpToolException(McpErrorCode.INVALID_ARGUMENT);
		}
	}

	record ById(UUID id) implements McpTeamReference {
		public ById {
			if (id == null) throw new McpToolException(McpErrorCode.INVALID_ARGUMENT);
		}
	}

	record ByName(String name) implements McpTeamReference {
		public ByName {
			if (name == null) throw new McpToolException(McpErrorCode.INVALID_ARGUMENT);
			name = name.replaceAll("(?U)\\s+", " ").strip();
			if (name.isEmpty()) throw new McpToolException(McpErrorCode.INVALID_ARGUMENT);
		}

		@Override
		public String toString() { return "ByName[redacted]"; }
	}
}
