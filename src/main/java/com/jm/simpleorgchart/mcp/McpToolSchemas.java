package com.jm.simpleorgchart.mcp;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Explicit wire contracts, independent of persistence and browser response models. */
final class McpToolSchemas {

	private static final String DIALECT = "https://json-schema.org/draft/2020-12/schema";
	private static final String NON_WHITESPACE = "[^\\s\\u0085\\u00a0\\u1680\\u2000-\\u200a\\u2028\\u2029\\u202f\\u205f\\u3000]";
	private static final Map<String, Object> STRING = Map.of("type", "string");
	private static final Map<String, Object> UUID = Map.of("type", "string", "format", "uuid");
	// format:email enforces RFC mailbox limits stricter than EmailAddress's supported 320 characters.
	// Keep normalization and exact validation in EmailAddress at the facade boundary.
	private static final Map<String, Object> EMAIL = Map.of("type", "string", "maxLength", 320);
	private static final Map<String, Object> COUNT = Map.of("type", "integer", "minimum", 0);
	private static final Map<String, Object> LIMIT = Map.of("type", "integer", "minimum", 1, "maximum", 100, "default", 25);
	private static final Map<String, Object> QUERY = Map.of("type", "string", "minLength", 3, "maxLength", 200,
			"pattern", "^" + NON_WHITESPACE);
	private static final Map<String, Object> TEAM_NAME = Map.of("type", "string", "minLength", 1, "pattern", NON_WHITESPACE);
	private static final Map<String, Object> TEAM = object(Map.of("id", UUID, "name", STRING, "colour", STRING),
			List.of("id", "name", "colour"));
	private static final Map<String, Object> JOB_ROLE = object(Map.of("id", UUID, "name", STRING), List.of("id", "name"));
	private static final Map<String, Object> MANAGER = object(Map.of("id", UUID, "fullName", STRING, "email", EMAIL),
			List.of("id", "fullName", "email"));
	private static final Map<String, Object> PERSON = object(Map.of(
			"id", UUID, "fullName", STRING, "email", EMAIL, "supplierName", nullable(STRING),
			"team", nullable(TEAM), "jobRole", nullable(JOB_ROLE), "manager", nullable(MANAGER), "directReportCount", COUNT),
			List.of("id", "fullName", "email", "supplierName", "team", "jobRole", "manager", "directReportCount"));

	private McpToolSchemas() { }

	static Map<String, Object> searchInput() {
		return document(object(Map.of("query", QUERY, "limit", LIMIT, "cursor", STRING), List.of("query")));
	}

	static Map<String, Object> exactPersonInput(boolean byEmail) {
		String field = byEmail ? "email" : "personId";
		return document(object(Map.of(field, byEmail ? EMAIL : UUID), List.of(field)));
	}

	static Map<String, Object> personReferenceInput(boolean paginated) {
		return referenceInput("personId", "email", EMAIL, paginated);
	}

	static Map<String, Object> teamReferenceInput(boolean paginated) {
		return referenceInput("teamId", "teamName", TEAM_NAME, paginated);
	}

	static Map<String, Object> pageInput() {
		return document(object(Map.of("limit", LIMIT, "cursor", STRING), List.of()));
	}

	static Map<String, Object> personOutput() { return document(PERSON); }
	static Map<String, Object> peoplePageOutput() { return pageOutput(PERSON); }
	static Map<String, Object> jobRolesPageOutput() { return pageOutput(JOB_ROLE); }

	static Map<String, Object> chainOutput() {
		return document(object(Map.of("items", Map.of("type", "array", "items", PERSON, "minItems", 1, "maxItems", 1_000)), List.of("items")));
	}

	static Map<String, Object> teamSizeOutput() {
		return document(object(Map.of("team", TEAM, "size", COUNT), List.of("team", "size")));
	}

	private static Map<String, Object> referenceInput(String id, String alternative, Map<String, Object> alternativeSchema, boolean paginated) {
		Map<String, Object> fields = new LinkedHashMap<>();
		fields.put(id, UUID);
		fields.put(alternative, alternativeSchema);
		if (paginated) {
			fields.put("limit", LIMIT);
			fields.put("cursor", STRING);
		}
		Map<String, Object> schema = new LinkedHashMap<>(object(Map.copyOf(fields), List.of()));
		schema.put("oneOf", List.of(Map.of("required", List.of(id)), Map.of("required", List.of(alternative))));
		return document(schema);
	}

	private static Map<String, Object> pageOutput(Map<String, Object> item) {
		Map<String, Object> schema = new LinkedHashMap<>(object(Map.of(
				"items", Map.of("type", "array", "items", item, "maxItems", 100),
				"hasMore", Map.of("type", "boolean"), "nextCursor", Map.of("type", "string", "minLength", 1)),
				List.of("items", "hasMore")));
		schema.put("oneOf", List.of(
				Map.of("properties", Map.of("hasMore", Map.of("const", true)), "required", List.of("nextCursor")),
				Map.of("properties", Map.of("hasMore", Map.of("const", false)), "not", Map.of("required", List.of("nextCursor")))));
		return document(schema);
	}

	private static Map<String, Object> nullable(Map<String, Object> schema) {
		return Map.of("anyOf", List.of(schema, Map.of("type", "null")));
	}

	private static Map<String, Object> object(Map<String, Object> properties, List<String> required) {
		return Map.of("type", "object", "properties", properties, "required", required, "additionalProperties", false);
	}

	private static Map<String, Object> document(Map<String, Object> schema) {
		Map<String, Object> document = new LinkedHashMap<>(schema);
		document.put("$schema", DIALECT);
		return Map.copyOf(document);
	}
}
