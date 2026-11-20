package com.jm.simpleorgchart.mcp;

import java.util.List;
import java.util.Map;

import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

public final class McpToolResultFactory {

	static final String INTERNAL_ERROR = "INTERNAL_ERROR";
	private static final String INTERNAL_MESSAGE = "The tool could not be completed.";
	private final JsonMapper mapper;

	public McpToolResultFactory(JsonMapper mapper) { this.mapper = mapper; }

	public CallToolResult success(Object value) {
		Map<String, Object> facts = mapper.convertValue(value, new TypeReference<>() { });
		return result(facts, false);
	}

	public CallToolResult chain(List<McpPersonView> people) {
		return success(Map.of("items", people));
	}

	CallToolResult failure(McpErrorCode code, String correlationId) {
		return error(code.name(), code.message(), correlationId);
	}

	CallToolResult unexpectedFailure(String correlationId) {
		return error(INTERNAL_ERROR, INTERNAL_MESSAGE, correlationId);
	}

	private CallToolResult error(String code, String message, String correlationId) {
		return result(Map.of("code", code, "message", message, "correlationId", correlationId), true);
	}

	private CallToolResult result(Map<String, Object> facts, boolean error) {
		// Compact JSON is also the text fallback: no facts or continuation data are lost in prose.
		return CallToolResult.builder().isError(error).structuredContent(facts)
				.addTextContent(mapper.writeValueAsString(facts)).build();
	}
}
