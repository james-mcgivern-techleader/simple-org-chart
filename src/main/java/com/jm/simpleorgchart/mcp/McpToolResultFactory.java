package com.jm.simpleorgchart.mcp;

import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.ArrayList;
import java.util.stream.Collectors;

import org.apache.commons.csv.CSVFormat;

import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

public final class McpToolResultFactory {

	static final String INTERNAL_ERROR = "INTERNAL_ERROR";
	private static final String INTERNAL_MESSAGE = "The tool could not be completed.";
	private static final List<String> PERSON_COLUMNS = List.of("id", "fullName", "email", "supplierName",
			"team.id", "team.name", "team.colour", "jobRole.id", "jobRole.name",
			"manager.id", "manager.fullName", "manager.email", "directReportCount");
	private final JsonMapper mapper;

	public McpToolResultFactory(JsonMapper mapper) { this.mapper = mapper; }

	public CallToolResult success(Object value) {
		Map<String, Object> facts = mapper.convertValue(value, new TypeReference<>() { });
		return result(facts, false);
	}

	public CallToolResult chain(List<McpPersonView> people) {
		return success(Map.of("items", people));
	}

	CallToolResult failure(McpToolException failure, String correlationId) {
		// McpToolException is final and permits only fixed application-owned messages.
		return error(failure.code().name(), failure.getMessage(), correlationId);
	}

	CallToolResult unexpectedFailure(String correlationId) {
		return error(INTERNAL_ERROR, INTERNAL_MESSAGE, correlationId);
	}

	private CallToolResult error(String code, String message, String correlationId) {
		return result(Map.of("code", code, "message", message, "correlationId", correlationId), true);
	}

	private CallToolResult result(Map<String, Object> facts, boolean error) {
		// Column-described person rows avoid repeating field names in every text fallback row.
		return CallToolResult.builder().isError(error).structuredContent(facts)
				.addTextContent(mapper.writeValueAsString(textFacts(facts))).build();
	}

	private static Map<String, Object> textFacts(Map<String, Object> facts) {
		if (!(facts.get("items") instanceof List<?> items) || items.isEmpty()
				|| !(items.getFirst() instanceof Map<?, ?> first) || !first.containsKey("fullName")) {
			return facts;
		}
		Map<String, Object> table = new LinkedHashMap<>(facts);
		List<List<Object>> rows = items.stream().map(item -> PERSON_COLUMNS.stream()
				.map(column -> columnValue((Map<?, ?>) item, column)).toList()).toList();
		List<List<Integer>> nullCells = new ArrayList<>();
		for (int row = 0; row < rows.size(); row++) {
			for (int column = 0; column < PERSON_COLUMNS.size(); column++) {
				if (rows.get(row).get(column) == null) nullCells.add(List.of(row, column));
			}
		}
		table.put("format", "csv");
		table.put("columns", PERSON_COLUMNS);
		// Explicit zero-based coordinates distinguish absent values from empty strings, without lossy sentinels.
		if (!nullCells.isEmpty()) table.put("nullCells", nullCells);
		table.put("items", rows.stream().map(row -> CSVFormat.DEFAULT.format(row.toArray()))
				.collect(Collectors.joining("\n")));
		return table;
	}

	private static Object columnValue(Map<?, ?> person, String column) {
		int separator = column.indexOf('.');
		if (separator < 0) return person.get(column);
		Object reference = person.get(column.substring(0, separator));
		return reference instanceof Map<?, ?> fields ? fields.get(column.substring(separator + 1)) : null;
	}
}
