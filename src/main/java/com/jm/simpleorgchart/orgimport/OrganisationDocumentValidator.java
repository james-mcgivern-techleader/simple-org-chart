package com.jm.simpleorgchart.orgimport;

import static java.util.Locale.ROOT;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.SupplierNames;

/** Performs reviewable, side-effect-free validation of a structurally accepted document. */
public final class OrganisationDocumentValidator {

	static final int MAX_NAME_LENGTH = 200;
	private static final Pattern COLOUR = Pattern.compile("^#[0-9a-fA-F]{6}$");

	public List<OrganisationImportIssue> validate(OrganisationDocumentV1 document) {
		Objects.requireNonNull(document, "Document is required");
		List<OrganisationImportIssue> issues = new ArrayList<>();
		validateTeams(document.teams(), issues);
		validateJobRoles(document.jobRoles(), issues);
		validatePeople(document.people(), issues);
		validateDuplicates(document, issues);
		return List.copyOf(issues);
	}

	static String normalizedKey(String value) {
		return value.strip().toLowerCase(ROOT);
	}

	static String normalizedColour(String colour) {
		return colour.toLowerCase(ROOT);
	}

	private static void validateTeams(
			List<OrganisationDocumentV1.TeamEntry> teams,
			List<OrganisationImportIssue> issues) {
		for (int index = 0; index < teams.size(); index++) {
			OrganisationDocumentV1.TeamEntry team = teams.get(index);
			String location = "/teams/" + index;
			validateRequiredName(team.name(), location + "/name", issues);
			validateColour(team.colour(), location + "/colour", issues);
		}
	}

	private static void validateJobRoles(
			List<OrganisationDocumentV1.JobRoleEntry> jobRoles,
			List<OrganisationImportIssue> issues) {
		for (int index = 0; index < jobRoles.size(); index++) {
			validateRequiredName(jobRoles.get(index).name(), "/jobRoles/" + index + "/name", issues);
		}
	}

	private static void validatePeople(
			List<OrganisationDocumentV1.PersonEntry> people,
			List<OrganisationImportIssue> issues) {
		for (int index = 0; index < people.size(); index++) {
			OrganisationDocumentV1.PersonEntry person = people.get(index);
			String location = "/people/" + index;
			for (String property : person.missingNullableProperties()) {
				issues.add(issue(OrganisationImportIssueCode.REQUIRED_VALUE, location + "/" + property));
			}
			validateFullName(person.fullName(), location + "/fullName", issues);
			validateRequiredEmail(person.email(), location + "/email", issues);
			validateRequiredName(person.jobRole(), location + "/jobRole", issues);
			validateOptionalName(person.team(), location + "/team", issues);
			validateOptionalEmail(person.managerEmail(), location + "/managerEmail", issues);
			validateOptionalSupplierName(person.supplierName(), location + "/supplierName", issues);
			if (person.administrator() == null) {
				issues.add(issue(OrganisationImportIssueCode.REQUIRED_VALUE, location + "/administrator"));
			}
		}
	}

	private static void validateDuplicates(OrganisationDocumentV1 document, List<OrganisationImportIssue> issues) {
		duplicateNames(document.teams().stream().map(OrganisationDocumentV1.TeamEntry::name).toList(), "/teams/",
				OrganisationImportIssueCode.DUPLICATE_TEAM_NAME, issues);
		duplicateNames(document.jobRoles().stream().map(OrganisationDocumentV1.JobRoleEntry::name).toList(), "/jobRoles/",
				OrganisationImportIssueCode.DUPLICATE_JOB_ROLE_NAME, issues);
		duplicateEmails(document.people(), issues);
	}

	private static void duplicateNames(
			List<String> values,
			String collectionLocation,
			OrganisationImportIssueCode code,
			List<OrganisationImportIssue> issues) {
		Map<String, List<Integer>> indexesByKey = new HashMap<>();
		for (int index = 0; index < values.size(); index++) {
			String value = values.get(index);
			if (validName(value)) {
				indexesByKey.computeIfAbsent(normalizedKey(value), ignored -> new ArrayList<>()).add(index);
			}
		}
		indexesByKey.values().stream().filter(indexes -> indexes.size() > 1).flatMap(List::stream).sorted()
				.forEach(index -> issues.add(issue(code, collectionLocation + index + "/name")));
	}

	private static void duplicateEmails(
			List<OrganisationDocumentV1.PersonEntry> people,
			List<OrganisationImportIssue> issues) {
		Map<String, List<Integer>> indexesByEmail = new HashMap<>();
		for (int index = 0; index < people.size(); index++) {
			String email = people.get(index).email();
			if (validEmail(email)) {
				indexesByEmail.computeIfAbsent(EmailAddress.of(email).value(), ignored -> new ArrayList<>()).add(index);
			}
		}
		indexesByEmail.values().stream().filter(indexes -> indexes.size() > 1).flatMap(List::stream).sorted()
				.forEach(index -> issues.add(issue(OrganisationImportIssueCode.DUPLICATE_PERSON_EMAIL,
						"/people/" + index + "/email")));
	}

	private static void validateFullName(String value, String location, List<OrganisationImportIssue> issues) {
		if (value == null) {
			issues.add(issue(OrganisationImportIssueCode.REQUIRED_VALUE, location));
		} else if (value.isBlank()) {
			issues.add(issue(OrganisationImportIssueCode.BLANK_VALUE, location));
		} else if (value.length() > MAX_NAME_LENGTH) {
			issues.add(issue(OrganisationImportIssueCode.VALUE_TOO_LONG, location));
		}
	}

	private static void validateRequiredName(String value, String location, List<OrganisationImportIssue> issues) {
		if (value == null) {
			issues.add(issue(OrganisationImportIssueCode.REQUIRED_VALUE, location));
		} else if (value.strip().isEmpty()) {
			issues.add(issue(OrganisationImportIssueCode.BLANK_VALUE, location));
		} else if (value.strip().length() > MAX_NAME_LENGTH) {
			issues.add(issue(OrganisationImportIssueCode.VALUE_TOO_LONG, location));
		}
	}

	private static void validateOptionalName(String value, String location, List<OrganisationImportIssue> issues) {
		if (value != null && value.strip().length() > MAX_NAME_LENGTH) {
			issues.add(issue(OrganisationImportIssueCode.VALUE_TOO_LONG, location));
		}
	}

	private static void validateOptionalSupplierName(String value, String location, List<OrganisationImportIssue> issues) {
		if (value == null) {
			return;
		}
		try {
			SupplierNames.normalize(value);
		} catch (IllegalArgumentException exception) {
			issues.add(issue(OrganisationImportIssueCode.VALUE_TOO_LONG, location));
		}
	}

	private static void validateRequiredEmail(String value, String location, List<OrganisationImportIssue> issues) {
		if (value == null) {
			issues.add(issue(OrganisationImportIssueCode.REQUIRED_VALUE, location));
		} else if (!validEmail(value)) {
			issues.add(issue(OrganisationImportIssueCode.INVALID_EMAIL, location));
		}
	}

	private static void validateOptionalEmail(String value, String location, List<OrganisationImportIssue> issues) {
		if (value != null && !validEmail(value)) {
			issues.add(issue(OrganisationImportIssueCode.INVALID_EMAIL, location));
		}
	}

	private static void validateColour(String value, String location, List<OrganisationImportIssue> issues) {
		if (value == null) {
			issues.add(issue(OrganisationImportIssueCode.REQUIRED_VALUE, location));
		} else if (!COLOUR.matcher(value).matches()) {
			issues.add(issue(OrganisationImportIssueCode.INVALID_COLOUR, location));
		}
	}

	private static boolean validName(String value) {
		return value != null && !value.strip().isEmpty() && value.strip().length() <= MAX_NAME_LENGTH;
	}

	private static boolean validEmail(String value) {
		if (value == null) {
			return false;
		}
		try {
			EmailAddress.of(value);
			return true;
		} catch (IllegalArgumentException ignored) {
			return false;
		}
	}

	private static OrganisationImportIssue issue(OrganisationImportIssueCode code, String location) {
		return new OrganisationImportIssue(code, location);
	}
}
