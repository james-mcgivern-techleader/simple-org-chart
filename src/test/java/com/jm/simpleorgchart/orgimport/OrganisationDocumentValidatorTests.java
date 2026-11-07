package com.jm.simpleorgchart.orgimport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.groups.Tuple.tuple;

import java.util.List;

import org.junit.jupiter.api.Test;

class OrganisationDocumentValidatorTests {

	private final OrganisationDocumentValidator validator = new OrganisationDocumentValidator();

	@Test
	void reportsMissingRequiredPropertiesAtTheirJsonPointers() {
		List<OrganisationImportIssue> issues = validator.validate(new OrganisationDocumentV1(1,
				List.of(new OrganisationDocumentV1.TeamEntry(null, null)),
				List.of(new OrganisationDocumentV1.JobRoleEntry(null)),
				List.of(new OrganisationDocumentV1.PersonEntry(null, null, null, null, null, null, null))));

		assertThat(issues).extracting(OrganisationImportIssue::code, OrganisationImportIssue::location).containsExactly(
				tuple(OrganisationImportIssueCode.REQUIRED_VALUE, "/teams/0/name"),
				tuple(OrganisationImportIssueCode.REQUIRED_VALUE, "/teams/0/colour"),
				tuple(OrganisationImportIssueCode.REQUIRED_VALUE, "/jobRoles/0/name"),
				tuple(OrganisationImportIssueCode.REQUIRED_VALUE, "/people/0/fullName"),
				tuple(OrganisationImportIssueCode.REQUIRED_VALUE, "/people/0/email"),
				tuple(OrganisationImportIssueCode.REQUIRED_VALUE, "/people/0/jobRole"),
				tuple(OrganisationImportIssueCode.REQUIRED_VALUE, "/people/0/administrator"));
	}

	@Test
	void reportsBlankOverlongAndInvalidValuesAtTheirJsonPointers() {
		List<OrganisationImportIssue> issues = validator.validate(new OrganisationDocumentV1(1,
				List.of(new OrganisationDocumentV1.TeamEntry(" ", "#aabbcg")),
				List.of(new OrganisationDocumentV1.JobRoleEntry("x".repeat(201))),
				List.of(new OrganisationDocumentV1.PersonEntry("x".repeat(201), "not-an-email", "Engineer", null,
						"also-not-an-email", "x".repeat(201), false))));

		assertThat(issues).extracting(OrganisationImportIssue::code, OrganisationImportIssue::location).containsExactly(
				tuple(OrganisationImportIssueCode.BLANK_VALUE, "/teams/0/name"),
				tuple(OrganisationImportIssueCode.INVALID_COLOUR, "/teams/0/colour"),
				tuple(OrganisationImportIssueCode.VALUE_TOO_LONG, "/jobRoles/0/name"),
				tuple(OrganisationImportIssueCode.VALUE_TOO_LONG, "/people/0/fullName"),
				tuple(OrganisationImportIssueCode.INVALID_EMAIL, "/people/0/email"),
				tuple(OrganisationImportIssueCode.INVALID_EMAIL, "/people/0/managerEmail"),
				tuple(OrganisationImportIssueCode.VALUE_TOO_LONG, "/people/0/supplierName"));
	}

	@Test
	void countsFullNameWhitespaceTowardStorageLimitButKeepsCatalogueNormalization() {
		List<OrganisationImportIssue> issues = validator.validate(new OrganisationDocumentV1(1,
				List.of(new OrganisationDocumentV1.TeamEntry(" " + "t".repeat(200), "#123456")),
				List.of(new OrganisationDocumentV1.JobRoleEntry(" " + "r".repeat(200))),
				List.of(
						new OrganisationDocumentV1.PersonEntry(" " + "a".repeat(199), "valid@example.com", "Engineer", null, null, null, false),
						new OrganisationDocumentV1.PersonEntry(" " + "a".repeat(200), "invalid@example.com", "Engineer", null, null, null, false))));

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
						new OrganisationDocumentV1.JobRoleEntry("engineer")),
				List.of(
						new OrganisationDocumentV1.PersonEntry("Ada", " ADA@EXAMPLE.COM ", "Engineer", null, null, null, false),
						new OrganisationDocumentV1.PersonEntry("Grace", "ada@example.com", "Engineer", null, null, null, false))));

		assertThat(issues).extracting(OrganisationImportIssue::code, OrganisationImportIssue::location).containsExactly(
				tuple(OrganisationImportIssueCode.DUPLICATE_TEAM_NAME, "/teams/0/name"),
				tuple(OrganisationImportIssueCode.DUPLICATE_TEAM_NAME, "/teams/1/name"),
				tuple(OrganisationImportIssueCode.DUPLICATE_JOB_ROLE_NAME, "/jobRoles/0/name"),
				tuple(OrganisationImportIssueCode.DUPLICATE_JOB_ROLE_NAME, "/jobRoles/1/name"),
				tuple(OrganisationImportIssueCode.DUPLICATE_PERSON_EMAIL, "/people/0/email"),
				tuple(OrganisationImportIssueCode.DUPLICATE_PERSON_EMAIL, "/people/1/email"));
	}
}
