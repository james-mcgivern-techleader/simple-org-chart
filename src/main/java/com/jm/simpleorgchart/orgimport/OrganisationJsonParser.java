package com.jm.simpleorgchart.orgimport;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonParser;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.core.exc.StreamConstraintsException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Parses only the bounded, structural v1 organisation JSON contract. */
public final class OrganisationJsonParser {

	private static final Set<String> ROOT_PROPERTIES = Set.of("orgVersion", "teams", "jobRoles", "positions", "people");
	private static final Set<String> TEAM_PROPERTIES = Set.of("name", "colour");
	private static final Set<String> JOB_ROLE_PROPERTIES = Set.of("name");
	private static final Set<String> PERSON_PROPERTIES = Set.of(
			"fullName", "email", "supplierName", "administrator");
	private static final Set<String> POSITION_PROPERTIES = Set.of("id", "jobRole", "team", "managerPositionId", "occupantEmail");
	private static final JsonMapper MAPPER = JsonMapper.builder()
			.enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
			.enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
			.enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
			.build();

	public OrganisationJsonParseResult parse(byte[] source) {
		Objects.requireNonNull(source, "Organisation JSON is required");
		if (source.length > OrganisationJsonLimits.MAX_BYTES) {
			return rejected(OrganisationImportIssueCode.FILE_TOO_LARGE, null);
		}

		try {
			String text = StandardCharsets.UTF_8.newDecoder()
					.onMalformedInput(CodingErrorAction.REPORT)
					.onUnmappableCharacter(CodingErrorAction.REPORT)
					.decode(ByteBuffer.wrap(source)).toString();
			// Raw NULs cannot occur in JSON and identify BOM-less UTF-16/32 input.
			if (text.indexOf('\0') >= 0) return rejected(OrganisationImportIssueCode.INVALID_UTF8, null);
			if (text.startsWith("\uFEFF")) text = text.substring(1);
			JsonNode root = MAPPER.readTree(text);
			if (root == null) {
				return rejected(OrganisationImportIssueCode.MALFORMED_JSON, null);
			}
			return parseRoot(root);
		} catch (CharacterCodingException exception) {
			return rejected(OrganisationImportIssueCode.INVALID_UTF8, null);
		} catch (StreamConstraintsException exception) {
			return rejected(OrganisationImportIssueCode.MALFORMED_JSON, null);
		} catch (JacksonException exception) {
			return rejected(codeFor(exception), locationFor(exception));
		}
	}

	private static OrganisationJsonParseResult parseRoot(JsonNode root) {
		if (!root.isObject()) {
			return rejected(OrganisationImportIssueCode.NON_OBJECT_ROOT, null);
		}
		OrganisationImportIssue unknownRootProperty = unknownProperty(root, ROOT_PROPERTIES, "");
		if (unknownRootProperty != null) {
			return rejected(unknownRootProperty);
		}

		JsonNode orgVersion = root.get("orgVersion");
		if (orgVersion == null) {
			return rejected(OrganisationImportIssueCode.MISSING_ORG_VERSION, "/orgVersion");
		}
		if (!orgVersion.isInt()) {
			return rejected(OrganisationImportIssueCode.WRONG_JSON_TYPE, "/orgVersion");
		}
		if (orgVersion.intValue() != 1) {
			return rejected(OrganisationImportIssueCode.UNSUPPORTED_VERSION, "/orgVersion");
		}

		JsonNode teams = requiredArray(root, "teams");
		if (teams == null) {
			return missingOrWrongArray(root, "teams");
		}
		JsonNode jobRoles = requiredArray(root, "jobRoles");
		if (jobRoles == null) {
			return missingOrWrongArray(root, "jobRoles");
		}
		JsonNode positions = requiredArray(root, "positions");
		if (positions == null) return missingOrWrongArray(root, "positions");
		if (positions.size() > OrganisationJsonLimits.MAX_ARRAY_ENTRIES) {
			return rejected(OrganisationImportIssueCode.TOO_MANY_ENTRIES, "/positions");
		}
		JsonNode people = requiredArray(root, "people");
		if (people == null) {
			return missingOrWrongArray(root, "people");
		}
		if (teams.size() > OrganisationJsonLimits.MAX_ARRAY_ENTRIES) {
			return rejected(OrganisationImportIssueCode.TOO_MANY_ENTRIES, "/teams");
		}
		if (jobRoles.size() > OrganisationJsonLimits.MAX_ARRAY_ENTRIES) {
			return rejected(OrganisationImportIssueCode.TOO_MANY_ENTRIES, "/jobRoles");
		}
		if (people.size() > OrganisationJsonLimits.MAX_ARRAY_ENTRIES) {
			return rejected(OrganisationImportIssueCode.TOO_MANY_ENTRIES, "/people");
		}

		List<OrganisationDocumentV1.TeamEntry> parsedTeams = new ArrayList<>(teams.size());
		for (int index = 0; index < teams.size(); index++) {
			JsonNode team = teams.get(index);
			String location = "/teams/" + index;
			OrganisationImportIssue issue = validateObject(team, TEAM_PROPERTIES, location);
			if (issue != null) {
				return rejected(issue);
			}
			issue = validateNullableStringProperties(team, TEAM_PROPERTIES, location);
			if (issue != null) {
				return rejected(issue);
			}
			parsedTeams.add(new OrganisationDocumentV1.TeamEntry(nullableText(team, "name"), nullableText(team, "colour")));
		}

		List<OrganisationDocumentV1.JobRoleEntry> parsedJobRoles = new ArrayList<>(jobRoles.size());
		for (int index = 0; index < jobRoles.size(); index++) {
			JsonNode jobRole = jobRoles.get(index);
			String location = "/jobRoles/" + index;
			OrganisationImportIssue issue = validateObject(jobRole, JOB_ROLE_PROPERTIES, location);
			if (issue != null) {
				return rejected(issue);
			}
			issue = validateNullableStringProperties(jobRole, JOB_ROLE_PROPERTIES, location);
			if (issue != null) {
				return rejected(issue);
			}
			parsedJobRoles.add(new OrganisationDocumentV1.JobRoleEntry(nullableText(jobRole, "name")));
		}

		List<OrganisationDocumentV1.PositionEntry> parsedPositions = new ArrayList<>(positions.size());
		for (int index = 0; index < positions.size(); index++) {
			JsonNode position = positions.get(index);
			String location = "/positions/" + index;
			OrganisationImportIssue issue = validateObject(position, POSITION_PROPERTIES, location);
			if (issue != null) return rejected(issue);
			issue = validateNullableStringProperties(position, POSITION_PROPERTIES, location);
			if (issue != null) return rejected(issue);
			parsedPositions.add(new OrganisationDocumentV1.PositionEntry(nullableText(position, "id"),
					nullableText(position, "jobRole"), nullableText(position, "team"),
					nullableText(position, "managerPositionId"), nullableText(position, "occupantEmail"),
					List.of("managerPositionId", "occupantEmail").stream().filter(property -> !position.has(property)).toList()));
		}

		List<OrganisationDocumentV1.PersonEntry> parsedPeople = new ArrayList<>(people.size());
		for (int index = 0; index < people.size(); index++) {
			JsonNode person = people.get(index);
			String location = "/people/" + index;
			OrganisationImportIssue issue = validateObject(person, PERSON_PROPERTIES, location);
			if (issue != null) {
				return rejected(issue);
			}
			issue = validateNullableStringProperties(person,
					Set.of("fullName", "email", "supplierName"), location);
			if (issue != null) {
				return rejected(issue);
			}
			JsonNode administrator = person.get("administrator");
			if (administrator != null && !administrator.isNull() && !administrator.isBoolean()) {
				return rejected(OrganisationImportIssueCode.WRONG_JSON_TYPE, location + "/administrator");
			}
			parsedPeople.add(new OrganisationDocumentV1.PersonEntry(
					nullableText(person, "fullName"),
					nullableText(person, "email"),
					nullableText(person, "supplierName"),
					administrator == null || administrator.isNull() ? null : administrator.booleanValue(),
					List.of("supplierName").stream()
							.filter(property -> !person.has(property)).toList()));
		}

		return new OrganisationJsonParseResult.Accepted(
				new OrganisationDocumentV1(1, parsedTeams, parsedJobRoles, parsedPositions, parsedPeople));
	}

	private static JsonNode requiredArray(JsonNode root, String property) {
		JsonNode value = root.get(property);
		return value != null && value.isArray() ? value : null;
	}

	private static OrganisationJsonParseResult missingOrWrongArray(JsonNode root, String property) {
		return rejected(root.get(property) == null ? OrganisationImportIssueCode.MISSING_TOP_LEVEL_ARRAY
				: OrganisationImportIssueCode.WRONG_JSON_TYPE, "/" + property);
	}

	private static OrganisationImportIssue validateObject(JsonNode node, Set<String> expectedProperties, String location) {
		if (!node.isObject()) {
			return new OrganisationImportIssue(OrganisationImportIssueCode.WRONG_JSON_TYPE, location);
		}
		return unknownProperty(node, expectedProperties, location);
	}

	private static OrganisationImportIssue unknownProperty(JsonNode object, Set<String> expectedProperties, String location) {
		return object.propertyStream()
				.filter(property -> !expectedProperties.contains(property.getKey()))
				.findFirst()
				.map(property -> new OrganisationImportIssue(OrganisationImportIssueCode.UNKNOWN_PROPERTY,
						location + "/" + escapePointerToken(property.getKey())))
				.orElse(null);
	}

	private static OrganisationImportIssue validateNullableStringProperties(
			JsonNode object,
			Set<String> properties,
			String location) {
		for (String property : properties) {
			JsonNode value = object.get(property);
			if (value != null && !value.isNull() && !value.isTextual()) {
				return new OrganisationImportIssue(OrganisationImportIssueCode.WRONG_JSON_TYPE, location + "/" + property);
			}
		}
		return null;
	}

	private static String nullableText(JsonNode object, String property) {
		JsonNode value = object.get(property);
		return value == null || value.isNull() ? null : value.textValue();
	}

	private static String escapePointerToken(String token) {
		return token.replace("~", "~0").replace("/", "~1");
	}

	private static OrganisationImportIssueCode codeFor(JacksonException exception) {
		String message = exception.getOriginalMessage();
		if (message != null && message.contains("Duplicate Object property")) {
			return OrganisationImportIssueCode.DUPLICATE_OBJECT_KEY;
		}
		if (message != null && (message.contains("UTF-8") || message.contains("Invalid byte"))) {
			return OrganisationImportIssueCode.INVALID_UTF8;
		}
		return OrganisationImportIssueCode.MALFORMED_JSON;
	}

	private static String locationFor(JacksonException exception) {
		if (exception.processor() instanceof JsonParser parser) {
			String location = parser.streamReadContext().pathAsPointer().toString();
			return location.isEmpty() ? null : location;
		}
		return null;
	}

	private static OrganisationJsonParseResult.Rejected rejected(OrganisationImportIssueCode code, String location) {
		return rejected(new OrganisationImportIssue(code, location));
	}

	private static OrganisationJsonParseResult.Rejected rejected(OrganisationImportIssue issue) {
		return new OrganisationJsonParseResult.Rejected(List.of(issue));
	}
}
