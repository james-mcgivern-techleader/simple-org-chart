package com.jm.simpleorgchart.orgimport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.groups.Tuple.tuple;

import java.util.List;

import org.junit.jupiter.api.Test;

class OrganisationDocumentValidatorTests {

	private final OrganisationDocumentValidator validator = new OrganisationDocumentValidator();

	@Test
	void acceptsHexadecimalPositionIdsWithoutVersionOrVariantRestrictions() {
		for (String id : List.of("80000000-0000-0000-0000-000000000001",
				"aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee", "AAAAAAAA-BBBB-CCCC-DDDD-EEEEEEEEEEEE")) {
			assertThat(codes(OrganisationJsonParserTests.validDocument().replace("80000000-0000-0000-0000-000000000001", id)))
					.isEmpty();
		}
	}

	@Test
	void rejectsInvalidAndShortenedPositionUuids() {
		for (String id : List.of("not-a-uuid", "1-1-1-1-1", "80000000-0000-0000-0000-00000000000g")) {
			assertThat(codes(OrganisationJsonParserTests.validDocument().replace("80000000-0000-0000-0000-000000000001", id)))
					.contains("INVALID_POSITION_ID");
		}
	}

	@Test
	void requiresNullableManagerAndOccupantPropertiesButAllowsOmittedTeam() {
		String source = OrganisationJsonParserTests.validDocument();
		for (String property : List.of("managerPositionId", "occupantEmail")) {
			String missing = source.replace(property.equals("managerPositionId") ? "\"managerPositionId\":null," : "\"occupantEmail\":\" ADA@EXAMPLE.COM \"", "");
			missing = missing.replace(",}", "}");
			assertThat(codes(missing)).contains("REQUIRED_VALUE");
		}
		assertThat(codes(source.replace("\"team\":\" platform \",", ""))).isEmpty();
	}

	@Test
	void checksPositionReferencesAndOccupancy() {
		String source = OrganisationJsonParserTests.validDocument();
		assertThat(codes(source.replace(" engineer ", "missing"))).contains("JOB_ROLE_NOT_FOUND");
		assertThat(codes(source.replace(" platform ", "missing"))).contains("TEAM_NOT_FOUND");
		assertThat(codes(source.replace(" ADA@EXAMPLE.COM ", "missing@example.com"))).contains("OCCUPANT_NOT_FOUND");
		assertThat(codes(source.replace("\"managerPositionId\":null", "\"managerPositionId\":\"00000000-0000-0000-0000-000000000002\""))).contains("MANAGER_NOT_FOUND");
		assertThat(codes(source.replace("\"managerPositionId\":null", "\"managerPositionId\":\"80000000-0000-0000-0000-000000000001\""))).contains("SELF_MANAGER");
	}

	@Test
	void rejectsDuplicateIdsNormalizedOccupantsAndCycles() {
		String source = OrganisationJsonParserTests.validDocument();
		String position = "{\"id\":\"80000000-0000-0000-0000-000000000001\",\"jobRole\":\"Engineer\",\"team\":null,\"managerPositionId\":null,\"occupantEmail\":\"ada@example.com\"}";
		assertThat(codes(source.replace("\"positions\":[", "\"positions\":[" + position + ",")))
				.contains("DUPLICATE_POSITION_ID", "DUPLICATE_OCCUPANT");
		String second = position.replace("000000000001", "000000000002").replace("\"managerPositionId\":null", "\"managerPositionId\":\"80000000-0000-0000-0000-000000000001\"")
				.replace("\"ada@example.com\"", "null");
		assertThat(codes(source.replace("\"managerPositionId\":null", "\"managerPositionId\":\"80000000-0000-0000-0000-000000000002\"")
				.replace("\"positions\":[", "\"positions\":[" + second + ","))).contains("REPORTING_CYCLE");
	}

	@Test
	void resolvesReferencesToRetainedPeoplePositionsAndCatalogues() {
		var roleId = java.util.UUID.randomUUID();
		var teamId = java.util.UUID.randomUUID();
		var personId = java.util.UUID.randomUUID();
		var managerId = java.util.UUID.fromString("80000000-0000-0000-0000-000000000002");
		var snapshot = new OrganisationDataSnapshot(
				List.of(new OrganisationDataSnapshot.PersonSnapshot(personId, "Ada", com.jm.simpleorgchart.user.EmailAddress.of("ada@example.com"), null,
						java.util.Set.of(com.jm.simpleorgchart.user.UserRole.USER), com.jm.simpleorgchart.user.UserOnboardingState.COMPLETE)),
				List.of(new OrganisationDataSnapshot.PositionSnapshot(managerId, roleId, null, null, null)),
				List.of(new OrganisationDataSnapshot.TeamSnapshot(teamId, "Platform", "#123abc")),
				List.of(new OrganisationDataSnapshot.JobRoleSnapshot(roleId, "Engineer")));
		var document = new OrganisationDocumentV1(1, List.of(), List.of(), List.of(
				new OrganisationDocumentV1.PositionEntry("80000000-0000-0000-0000-000000000001", " engineer ", " platform ",
						managerId.toString(), " ADA@EXAMPLE.COM ")), List.of());
		assertThat(validator.validate(document)).extracting(i -> i.code().name())
				.contains("JOB_ROLE_NOT_FOUND", "TEAM_NOT_FOUND", "OCCUPANT_NOT_FOUND", "MANAGER_NOT_FOUND");
		assertThat(validator.validate(document, snapshot)).isEmpty();
	}

	@Test
	void reportsCyclesThroughRetainedPositions() {
		var roleId = java.util.UUID.randomUUID();
		var first = java.util.UUID.fromString("80000000-0000-0000-0000-000000000001");
		var second = java.util.UUID.fromString("80000000-0000-0000-0000-000000000002");
		var snapshot = new OrganisationDataSnapshot(List.of(),
				List.of(new OrganisationDataSnapshot.PositionSnapshot(first, roleId, null, null, null),
						new OrganisationDataSnapshot.PositionSnapshot(second, roleId, null, first, null)),
				List.of(), List.of(new OrganisationDataSnapshot.JobRoleSnapshot(roleId, "Engineer")));
		var document = new OrganisationDocumentV1(1, List.of(), List.of(), List.of(
				new OrganisationDocumentV1.PositionEntry(first.toString(), "Engineer", null, second.toString(), null)), List.of());
		assertThat(validator.validate(document, snapshot)).extracting(i -> i.code().name()).contains("REPORTING_CYCLE");
	}

	private List<String> codes(String source) {
		var result = new OrganisationJsonParser().parse(source.getBytes(java.nio.charset.StandardCharsets.UTF_8));
		assertThat(result).isInstanceOf(OrganisationJsonParseResult.Accepted.class);
		return validator.validate(((OrganisationJsonParseResult.Accepted) result).document()).stream().map(i -> i.code().name()).toList();
	}


	@Test
	void reportsMissingRequiredPropertiesAtTheirJsonPointers() {
		List<OrganisationImportIssue> issues = validator.validate(new OrganisationDocumentV1(1,
				List.of(new OrganisationDocumentV1.TeamEntry(null, null)),
				List.of(new OrganisationDocumentV1.JobRoleEntry(null)), List.of(),
				List.of(new OrganisationDocumentV1.PersonEntry(null, null, null, null))));

		assertThat(issues).extracting(OrganisationImportIssue::code, OrganisationImportIssue::location).containsExactly(
				tuple(OrganisationImportIssueCode.REQUIRED_VALUE, "/teams/0/name"),
				tuple(OrganisationImportIssueCode.REQUIRED_VALUE, "/teams/0/colour"),
				tuple(OrganisationImportIssueCode.REQUIRED_VALUE, "/jobRoles/0/name"),
				tuple(OrganisationImportIssueCode.REQUIRED_VALUE, "/people/0/fullName"),
				tuple(OrganisationImportIssueCode.REQUIRED_VALUE, "/people/0/email"),
				tuple(OrganisationImportIssueCode.REQUIRED_VALUE, "/people/0/administrator"));
	}

	@Test
	void reportsBlankOverlongAndInvalidValuesAtTheirJsonPointers() {
		List<OrganisationImportIssue> issues = validator.validate(new OrganisationDocumentV1(1,
				List.of(new OrganisationDocumentV1.TeamEntry(" ", "#aabbcg")),
				List.of(new OrganisationDocumentV1.JobRoleEntry("x".repeat(201))), List.of(),
				List.of(new OrganisationDocumentV1.PersonEntry("x".repeat(201), "not-an-email", "x".repeat(201), false))));

		assertThat(issues).extracting(OrganisationImportIssue::code, OrganisationImportIssue::location).containsExactly(
				tuple(OrganisationImportIssueCode.BLANK_VALUE, "/teams/0/name"),
				tuple(OrganisationImportIssueCode.INVALID_COLOUR, "/teams/0/colour"),
				tuple(OrganisationImportIssueCode.VALUE_TOO_LONG, "/jobRoles/0/name"),
				tuple(OrganisationImportIssueCode.VALUE_TOO_LONG, "/people/0/fullName"),
				tuple(OrganisationImportIssueCode.INVALID_EMAIL, "/people/0/email"),
				tuple(OrganisationImportIssueCode.VALUE_TOO_LONG, "/people/0/supplierName"));
	}

	@Test
	void countsFullNameWhitespaceTowardStorageLimitButKeepsCatalogueNormalization() {
		List<OrganisationImportIssue> issues = validator.validate(new OrganisationDocumentV1(1,
				List.of(new OrganisationDocumentV1.TeamEntry(" " + "t".repeat(200), "#123456")),
				List.of(new OrganisationDocumentV1.JobRoleEntry(" " + "r".repeat(200))), List.of(),
				List.of(
						new OrganisationDocumentV1.PersonEntry(" " + "a".repeat(199), "valid@example.com", null, false),
						new OrganisationDocumentV1.PersonEntry(" " + "a".repeat(200), "invalid@example.com", null, false))));

		assertThat(issues).extracting(OrganisationImportIssue::code, OrganisationImportIssue::location).containsExactly(
				tuple(OrganisationImportIssueCode.VALUE_TOO_LONG, "/people/1/fullName"));
	}

	@Test
	void reportsEveryNormalizedDuplicateIncludingWhitespaceAndCaseVariants() {
		List<OrganisationImportIssue> issues = validator.validate(new OrganisationDocumentV1(1,
				List.of(
						new OrganisationDocumentV1.TeamEntry(" Engineering ", "#AABBCC"),
						new OrganisationDocumentV1.TeamEntry("engineering", "#aabbcc")),
				List.of(
						new OrganisationDocumentV1.JobRoleEntry(" Engineer "),
						new OrganisationDocumentV1.JobRoleEntry("engineer")), List.of(),
				List.of(
						new OrganisationDocumentV1.PersonEntry("Ada", " ADA@EXAMPLE.COM ", null, false),
						new OrganisationDocumentV1.PersonEntry("Grace", "ada@example.com", null, false))));

		assertThat(issues).extracting(OrganisationImportIssue::code, OrganisationImportIssue::location).containsExactly(
				tuple(OrganisationImportIssueCode.DUPLICATE_TEAM_NAME, "/teams/0/name"),
				tuple(OrganisationImportIssueCode.DUPLICATE_TEAM_NAME, "/teams/1/name"),
				tuple(OrganisationImportIssueCode.DUPLICATE_JOB_ROLE_NAME, "/jobRoles/0/name"),
				tuple(OrganisationImportIssueCode.DUPLICATE_JOB_ROLE_NAME, "/jobRoles/1/name"),
				tuple(OrganisationImportIssueCode.DUPLICATE_PERSON_EMAIL, "/people/0/email"),
				tuple(OrganisationImportIssueCode.DUPLICATE_PERSON_EMAIL, "/people/1/email"));
	}
}
