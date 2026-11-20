package com.jm.simpleorgchart.mcp;

import java.util.UUID;

import com.jm.simpleorgchart.user.EmailAddress;

/** An exact reference has one validated identifier, never two optional alternatives. */
public sealed interface McpPersonReference {

	static McpPersonReference of(String personId, String email) {
		if ((personId == null) == (email == null)) {
			throw new McpToolException(McpErrorCode.INVALID_ARGUMENT);
		}
		if (personId == null) return new ByEmail(email);
		try {
			UUID id = UUID.fromString(personId);
			if (!id.toString().equalsIgnoreCase(personId)) throw new IllegalArgumentException();
			return new ById(id);
		}
		catch (IllegalArgumentException exception) {
			throw new McpToolException(McpErrorCode.INVALID_ARGUMENT);
		}
	}

	record ById(UUID id) implements McpPersonReference {
		public ById {
			if (id == null) throw new McpToolException(McpErrorCode.INVALID_ARGUMENT);
		}
	}

	record ByEmail(String email) implements McpPersonReference {
		public ByEmail {
			try {
				email = EmailAddress.of(email).value();
			}
			catch (IllegalArgumentException exception) {
				throw new McpToolException(McpErrorCode.INVALID_ARGUMENT);
			}
		}

		@Override
		public String toString() { return "ByEmail[redacted]"; }
	}
}
