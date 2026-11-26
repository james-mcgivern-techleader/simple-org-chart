package com.jm.simpleorgchart.orgimport;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;

import java.util.List;

import org.junit.jupiter.api.Test;

class OrganisationJsonParserTests {

	private final OrganisationJsonParser parser = new OrganisationJsonParser();

	@Test
	void parsesExactPositionContractAndPersonOwnedValues() {
		var document = accepted(parser.parse(utf8(validDocument())));
		var json = tools.jackson.databind.json.JsonMapper.builder().build().valueToTree(document);
		assertThat(json.size()).isEqualTo(5);
		assertThat(json.at("/orgVersion").intValue()).isEqualTo(1);
		assertThat(json.at("/positions/0").size()).isEqualTo(5);
		assertThat(json.at("/positions/0/id").stringValue()).isEqualTo("80000000-0000-0000-0000-000000000001");
		assertThat(json.at("/positions/0/managerPositionId").isNull()).isTrue();
		assertThat(json.at("/people/0").size()).isEqualTo(4);
		assertThat(new OrganisationDocumentValidator().validate(document)).isEmpty();
	}

	@Test
	void requiresPositionsWithoutChangingVersion() {
		var issue = singleIssue(parser.parse(utf8("{\"orgVersion\":1,\"teams\":[],\"jobRoles\":[],\"people\":[]}")));
		assertThat(issue.code()).isEqualTo(OrganisationImportIssueCode.MISSING_TOP_LEVEL_ARRAY);
		assertThat(issue.location()).isEqualTo("/positions");
	}

	@org.junit.jupiter.params.ParameterizedTest
	@org.junit.jupiter.params.provider.ValueSource(strings = {"jobRole", "team", "managerEmail", "id", "positionId"})
	void rejectsLegacyAndOperationalPersonProperties(String property) {
		var source = validDocument().replace("\"fullName\":", "\"" + property + "\":null,\"fullName\":");
		assertThat(singleIssue(parser.parse(utf8(source))).code()).isEqualTo(OrganisationImportIssueCode.UNKNOWN_PROPERTY);
	}

	@Test
	void rejectsDuplicatePositionKeysAndUnknownOperationalProperties() {
		assertThat(singleIssue(parser.parse(utf8(validDocument().replace("\"id\":", "\"id\":null,\"id\":")))).code())
				.isEqualTo(OrganisationImportIssueCode.DUPLICATE_OBJECT_KEY);
		for (String property : List.of("code", "userId", "jobRoleId", "teamId")) {
			assertThat(singleIssue(parser.parse(utf8(validDocument().replace("\"id\":", "\"" + property + "\":null,\"id\":")))).code())
					.isEqualTo(OrganisationImportIssueCode.UNKNOWN_PROPERTY);
		}
	}

	@Test
	void boundsPositionsAndPreservesExistingArrayLimits() {
		String position = "{\"id\":\"80000000-0000-0000-0000-000000000001\",\"jobRole\":\"Engineer\",\"managerPositionId\":null,\"occupantEmail\":null}";
		String source = "{\"orgVersion\":1,\"teams\":[],\"jobRoles\":[],\"positions\":[%s],\"people\":[]}";
		assertThat(parser.parse(utf8(source.formatted(String.join(",", java.util.Collections.nCopies(1000, position))))))
				.isInstanceOf(OrganisationJsonParseResult.Accepted.class);
		assertThat(singleIssue(parser.parse(utf8(source.formatted(String.join(",", java.util.Collections.nCopies(1001, position)))))))
				.isEqualTo(new OrganisationImportIssue(OrganisationImportIssueCode.TOO_MANY_ENTRIES, "/positions"));
	}

	@Test
	void missingSupplierIsReviewableAndDiagnosticsDoNotExposeUnknownPropertyNames() {
		var missing = accepted(parser.parse(utf8(validDocument().replace("\"supplierName\":null,", ""))));
		assertThat(new OrganisationDocumentValidator().validate(missing)).containsExactly(
				new OrganisationImportIssue(OrganisationImportIssueCode.REQUIRED_VALUE, "/people/0/supplierName"));
		var issue = singleIssue(parser.parse(utf8(validDocument().replace("\"id\":", "\"hidden@example.com\":true,\"id\":"))));
		assertThat(issue.location()).isEqualTo("/positions/0");
		assertThat(issue.toString()).doesNotContain("hidden@example.com");
	}

	@org.junit.jupiter.params.ParameterizedTest
	@org.junit.jupiter.params.provider.ValueSource(strings = {"id", "jobRole", "team", "managerPositionId", "occupantEmail"})
	void rejectsNonStringPositionProperties(String property) {
		var mapper = tools.jackson.databind.json.JsonMapper.builder().build();
		var tree = mapper.readTree(validDocument());
		((tools.jackson.databind.node.ObjectNode) tree.at("/positions/0")).put(property, 42);
		assertThat(singleIssue(parser.parse(utf8(mapper.writeValueAsString(tree)))))
				.isEqualTo(new OrganisationImportIssue(OrganisationImportIssueCode.WRONG_JSON_TYPE, "/positions/0/" + property));
	}

	static String validDocument() {
		return """
			{"orgVersion":1,"teams":[{"name":"Platform","colour":"#123ABC"}],"jobRoles":[{"name":"Engineer"}],
			 "positions":[{"id":"80000000-0000-0000-0000-000000000001","jobRole":" engineer ","team":" platform ",
			 "managerPositionId":null,"occupantEmail":" ADA@EXAMPLE.COM "}],
			 "people":[{"fullName":"Ada","email":"ada@example.com","supplierName":null,"administrator":true}]}
			""";
	}

	@Test
	void rejectsMalformedJson() {
		assertThat(rejected(parser.parse(utf8("{\"orgVersion\": 1,"))))
				.extracting(OrganisationImportIssue::code)
				.containsExactly(OrganisationImportIssueCode.MALFORMED_JSON);
	}

	@Test
	void rejectsDuplicateObjectKey() {
		OrganisationImportIssue issue = singleIssue(parser.parse(utf8("""
				{"orgVersion":1,"orgVersion":1,"teams":[],"jobRoles":[],"positions":[],"people":[]}
				""")));

		assertThat(issue.code()).isEqualTo(OrganisationImportIssueCode.DUPLICATE_OBJECT_KEY);
		assertThat(issue.location()).isEqualTo("/orgVersion");
	}

	@Test
	void rejectsUnknownNestedProperty() {
		OrganisationImportIssue issue = singleIssue(parser.parse(utf8("""
				{"orgVersion":1,"teams":[{"name":"Engineering","colour":"#4f46e5","unknown":true}],"jobRoles":[],"positions":[],"people":[]}
				""")));

		assertThat(issue.code()).isEqualTo(OrganisationImportIssueCode.UNKNOWN_PROPERTY);
		assertThat(issue.location()).isEqualTo("/teams/0");
	}

	@Test
	void rejectsWrongJsonType() {
		OrganisationImportIssue issue = singleIssue(parser.parse(utf8("""
				{"orgVersion":1,"teams":{},"jobRoles":[],"positions":[],"people":[]}
				""")));

		assertThat(issue.code()).isEqualTo(OrganisationImportIssueCode.WRONG_JSON_TYPE);
		assertThat(issue.location()).isEqualTo("/teams");
	}

	@Test
	void rejectsUnsupportedVersion() {
		OrganisationImportIssue issue = singleIssue(parser.parse(utf8("""
				{"orgVersion":2,"teams":[],"jobRoles":[],"positions":[],"people":[]}
				""")));

		assertThat(issue.code()).isEqualTo(OrganisationImportIssueCode.UNSUPPORTED_VERSION);
		assertThat(issue.location()).isEqualTo("/orgVersion");
	}

	@Test
	void handlesOrRejectsUtf8ByteOrderMarkDeterministically() {
		byte[] body = utf8("{\"orgVersion\":1,\"teams\":[],\"jobRoles\":[],\"positions\":[],\"people\":[]}");
		byte[] bomPrefixed = new byte[body.length + 3];
		bomPrefixed[0] = (byte) 0xEF;
		bomPrefixed[1] = (byte) 0xBB;
		bomPrefixed[2] = (byte) 0xBF;
		System.arraycopy(body, 0, bomPrefixed, 3, body.length);

		assertThat(accepted(parser.parse(bomPrefixed)).orgVersion()).isEqualTo(1);
	}

	@org.junit.jupiter.params.ParameterizedTest
	@org.junit.jupiter.params.provider.ValueSource(strings = {"UTF-16", "UTF-16LE", "UTF-16BE", "UTF-32", "UTF-32LE", "UTF-32BE"})
	void rejectsNonUtf8EncodingsWithSafeIssue(String encoding) {
		byte[] source = "{\"orgVersion\":1,\"teams\":[],\"jobRoles\":[],\"positions\":[],\"people\":[]}"
				.getBytes(java.nio.charset.Charset.forName(encoding));
		assertThat(singleIssue(parser.parse(source)))
				.isEqualTo(new OrganisationImportIssue(OrganisationImportIssueCode.INVALID_UTF8, null));
	}

	@Test
	void rejectsMalformedUtf8WithSafeIssue() {
		byte[] source = utf8("{\"orgVersion\":1,\"teams\":[{\"name\":\"private\"}],\"jobRoles\":[],\"positions\":[],\"people\":[]}");
		source[40] = (byte) 0xc3;
		source[41] = (byte) 0x28;
		assertThat(singleIssue(parser.parse(source)))
				.isEqualTo(new OrganisationImportIssue(OrganisationImportIssueCode.INVALID_UTF8, null));
	}

	@Test
	void rejectsMoreThanFiveMillionBytes() {
		OrganisationImportIssue issue = singleIssue(parser.parse(new byte[5_000_001]));

		assertThat(issue.code()).isEqualTo(OrganisationImportIssueCode.FILE_TOO_LARGE);
		assertThat(issue.location()).isNull();
	}

	@Test
	void rejectsMoreThanOneThousandEntriesPerArray() {
		String team = "{\"name\":\"Engineering\",\"colour\":\"#4f46e5\"}";
		OrganisationImportIssue issue = singleIssue(parser.parse(utf8("""
				{"orgVersion":1,"teams":[%s],"jobRoles":[],"positions":[],"people":[]}
				""".formatted(String.join(",", java.util.Collections.nCopies(1_001, team))))));

		assertThat(issue.code()).isEqualTo(OrganisationImportIssueCode.TOO_MANY_ENTRIES);
		assertThat(issue.location()).isEqualTo("/teams");
	}

	private static byte[] utf8(String source) {
		return source.getBytes(UTF_8);
	}

	private static OrganisationDocumentV1 accepted(OrganisationJsonParseResult result) {
		if (result instanceof OrganisationJsonParseResult.Accepted accepted) {
			return accepted.document();
		}
		fail("Expected an accepted document but got %s", result);
		throw new AssertionError("unreachable");
	}

	private static List<OrganisationImportIssue> rejected(OrganisationJsonParseResult result) {
		if (result instanceof OrganisationJsonParseResult.Rejected rejected) {
			return rejected.issues();
		}
		fail("Expected rejected result but got %s", result);
		throw new AssertionError("unreachable");
	}

	private static OrganisationImportIssue singleIssue(OrganisationJsonParseResult result) {
		return rejected(result).getFirst();
	}
}
