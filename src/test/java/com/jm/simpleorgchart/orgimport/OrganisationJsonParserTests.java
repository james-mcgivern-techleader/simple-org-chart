package com.jm.simpleorgchart.orgimport;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;

import java.util.List;

import org.junit.jupiter.api.Test;

class OrganisationJsonParserTests {

	private final OrganisationJsonParser parser = new OrganisationJsonParser();

	@org.junit.jupiter.params.ParameterizedTest
	@org.junit.jupiter.params.provider.ValueSource(strings = {"team", "managerEmail", "supplierName"})
	void omittedNullablePropertyIsReviewableButExplicitNullIsValid(String property) {
		String complete = """
				{"orgVersion":1,"teams":[],"jobRoles":[],"people":[{
				 "fullName":"Ada","email":"ada@example.com","jobRole":"Engineer",
				 "team":null,"managerEmail":null,"supplierName":null,"administrator":false}]}
				""";
		var validator = new OrganisationDocumentValidator();
		assertThat(validator.validate(accepted(parser.parse(utf8(complete))))).isEmpty();
		var document = accepted(parser.parse(utf8(complete.replace("\"" + property + "\":null,", ""))));
		assertThat(validator.validate(document)).containsExactly(
				new OrganisationImportIssue(OrganisationImportIssueCode.REQUIRED_VALUE, "/people/0/" + property));
		var serialized = tools.jackson.databind.json.JsonMapper.builder().build().valueToTree(document);
		assertThat(serialized.size()).isEqualTo(4);
		assertThat(serialized.at("/people/0").size()).isEqualTo(7);
	}

	@Test
	void parsesVersionOneDocument() {
		OrganisationDocumentV1 document = accepted(parser.parse(utf8("""
				{
				  "orgVersion": 1,
				  "teams": [{ "name": "Engineering", "colour": "#4f46e5" }],
				  "jobRoles": [{ "name": "Software Engineer" }],
				  "people": [{
				    "fullName": "Ada Lovelace",
				    "email": "ada@example.com",
				    "jobRole": "Software Engineer",
				    "team": "Engineering",
				    "managerEmail": null,
				    "supplierName": null,
				    "administrator": true
				  }]
				}
				""")));

		assertThat(document.orgVersion()).isEqualTo(1);
		assertThat(document.teams()).containsExactly(new OrganisationDocumentV1.TeamEntry("Engineering", "#4f46e5"));
		assertThat(document.jobRoles()).containsExactly(new OrganisationDocumentV1.JobRoleEntry("Software Engineer"));
		assertThat(document.people()).containsExactly(new OrganisationDocumentV1.PersonEntry(
				"Ada Lovelace", "ada@example.com", "Software Engineer", "Engineering", null, null, true));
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
				{"orgVersion":1,"orgVersion":1,"teams":[],"jobRoles":[],"people":[]}
				""")));

		assertThat(issue.code()).isEqualTo(OrganisationImportIssueCode.DUPLICATE_OBJECT_KEY);
		assertThat(issue.location()).isEqualTo("/orgVersion");
	}

	@Test
	void rejectsUnknownNestedProperty() {
		OrganisationImportIssue issue = singleIssue(parser.parse(utf8("""
				{"orgVersion":1,"teams":[{"name":"Engineering","colour":"#4f46e5","unknown":true}],"jobRoles":[],"people":[]}
				""")));

		assertThat(issue.code()).isEqualTo(OrganisationImportIssueCode.UNKNOWN_PROPERTY);
		assertThat(issue.location()).isEqualTo("/teams/0");
	}

	@Test
	void rejectsWrongJsonType() {
		OrganisationImportIssue issue = singleIssue(parser.parse(utf8("""
				{"orgVersion":1,"teams":{},"jobRoles":[],"people":[]}
				""")));

		assertThat(issue.code()).isEqualTo(OrganisationImportIssueCode.WRONG_JSON_TYPE);
		assertThat(issue.location()).isEqualTo("/teams");
	}

	@Test
	void rejectsUnsupportedVersion() {
		OrganisationImportIssue issue = singleIssue(parser.parse(utf8("""
				{"orgVersion":2,"teams":[],"jobRoles":[],"people":[]}
				""")));

		assertThat(issue.code()).isEqualTo(OrganisationImportIssueCode.UNSUPPORTED_VERSION);
		assertThat(issue.location()).isEqualTo("/orgVersion");
	}

	@Test
	void handlesOrRejectsUtf8ByteOrderMarkDeterministically() {
		byte[] body = utf8("{\"orgVersion\":1,\"teams\":[],\"jobRoles\":[],\"people\":[]}");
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
		byte[] source = "{\"orgVersion\":1,\"teams\":[],\"jobRoles\":[],\"people\":[]}"
				.getBytes(java.nio.charset.Charset.forName(encoding));
		assertThat(singleIssue(parser.parse(source)))
				.isEqualTo(new OrganisationImportIssue(OrganisationImportIssueCode.INVALID_UTF8, null));
	}

	@Test
	void rejectsMalformedUtf8WithSafeIssue() {
		byte[] source = utf8("{\"orgVersion\":1,\"teams\":[{\"name\":\"private\"}],\"jobRoles\":[],\"people\":[]}");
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
				{"orgVersion":1,"teams":[%s],"jobRoles":[],"people":[]}
				""".formatted(String.join(",", java.util.Collections.nCopies(1_001, team))))));

		assertThat(issue.code()).isEqualTo(OrganisationImportIssueCode.TOO_MANY_ENTRIES);
		assertThat(issue.location()).isEqualTo("/teams");
	}

	@Test
	void acceptsStructurallyReadableEntriesWithMissingRequiredValues() {
		OrganisationDocumentV1 document = accepted(parser.parse(utf8("""
				{"orgVersion":1,"teams":[{}],"jobRoles":[{}],"people":[{"team":null,"managerEmail":null,"supplierName":null}]}
				""")));

		assertThat(document.teams()).containsExactly(new OrganisationDocumentV1.TeamEntry(null, null));
		assertThat(document.jobRoles()).containsExactly(new OrganisationDocumentV1.JobRoleEntry(null));
		assertThat(document.people()).containsExactly(new OrganisationDocumentV1.PersonEntry(null, null, null, null, null, null, null));
	}

	@Test
	void acceptsStructurallyReadableEntriesWithBlankOrInvalidDomainValues() {
		OrganisationDocumentV1 document = accepted(parser.parse(utf8("""
				{
				  "orgVersion": 1,
				  "teams": [{"name":" ","colour":"not-a-colour"}],
				  "jobRoles": [{"name":" "}],
				  "people": [{"fullName":" ","email":"not-an-email","jobRole":" ","team":" ","managerEmail":"not-an-email","supplierName":" ","administrator":false}]
				}
				""")));

		assertThat(document.teams()).containsExactly(new OrganisationDocumentV1.TeamEntry(" ", "not-a-colour"));
		assertThat(document.jobRoles()).containsExactly(new OrganisationDocumentV1.JobRoleEntry(" "));
		assertThat(document.people()).containsExactly(new OrganisationDocumentV1.PersonEntry(
				" ", "not-an-email", " ", " ", "not-an-email", " ", false));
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
