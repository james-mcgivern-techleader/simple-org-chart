package com.jm.simpleorgchart.orgimport;

import static java.util.Locale.ROOT;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

import com.jm.simpleorgchart.importworkflow.CanonicalUuid;
import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.SupplierNames;

/** Performs reviewable, side-effect-free validation of a structurally accepted document. */
public final class OrganisationDocumentValidator {

	static final int MAX_NAME_LENGTH = 200;
	private static final Pattern UUID_SYNTAX = Pattern.compile(CanonicalUuid.SYNTAX_PATTERN);
	private static final Pattern COLOUR = Pattern.compile("^#[0-9a-fA-F]{6}$");

	public List<OrganisationImportIssue> validate(OrganisationDocumentV1 document) {
		return validate(document, new OrganisationDataSnapshot(List.of(), List.of(), List.of(), List.of()));
	}

	/** Resolves portable references against document declarations and retained snapshot records. */
	public List<OrganisationImportIssue> validate(OrganisationDocumentV1 document, OrganisationDataSnapshot snapshot) {
		Objects.requireNonNull(snapshot, "Snapshot is required");
		Objects.requireNonNull(document, "Document is required");
		List<OrganisationImportIssue> issues = new ArrayList<>();
		validateTeams(document.teams(), issues);
		validateJobRoles(document.jobRoles(), issues);
		validatePeople(document.people(), issues);
		validateDuplicates(document, issues);
		validatePositions(document, snapshot, issues);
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
			validateOptionalSupplierName(person.supplierName(), location + "/supplierName", issues);
			if (person.administrator() == null) {
				issues.add(issue(OrganisationImportIssueCode.REQUIRED_VALUE, location + "/administrator"));
			}
		}
	}

	private static void validatePositions(OrganisationDocumentV1 document, OrganisationDataSnapshot snapshot, List<OrganisationImportIssue> issues) {
		if (document.positions().size() > OrganisationJsonLimits.MAX_ARRAY_ENTRIES) {
			issues.add(issue(OrganisationImportIssueCode.TOO_MANY_ENTRIES, "/positions"));
			return;
		}
		Set<String> roles = new HashSet<>();
		snapshot.jobRoles().forEach(role -> roles.add(normalizedKey(role.name())));
		document.jobRoles().stream().map(OrganisationDocumentV1.JobRoleEntry::name).filter(OrganisationDocumentValidator::validName)
				.map(OrganisationDocumentValidator::normalizedKey).forEach(roles::add);
		Set<String> teams = new HashSet<>();
		snapshot.teams().forEach(team -> teams.add(normalizedKey(team.name())));
		document.teams().stream().map(OrganisationDocumentV1.TeamEntry::name).filter(OrganisationDocumentValidator::validName)
				.map(OrganisationDocumentValidator::normalizedKey).forEach(teams::add);
		Set<String> people = new HashSet<>();
		snapshot.people().forEach(person -> people.add(person.email().value()));
		document.people().stream().map(OrganisationDocumentV1.PersonEntry::email).filter(OrganisationDocumentValidator::validEmail)
				.map(email -> EmailAddress.of(email).value()).forEach(people::add);
		Map<UUID, List<Integer>> ids = new HashMap<>();
		Map<String, List<Integer>> occupants = new HashMap<>();
		Map<UUID, UUID> managers = new HashMap<>();
		snapshot.positions().forEach(position -> {
			ids.put(position.id(), new ArrayList<>());
			if (position.managerPositionId() != null) managers.put(position.id(), position.managerPositionId());
		});
		for (int index = 0; index < document.positions().size(); index++) {
			var position = document.positions().get(index);
			String location = "/positions/" + index;
			for (String property : position.missingNullableProperties()) {
				issues.add(issue(OrganisationImportIssueCode.REQUIRED_VALUE, location + "/" + property));
			}
			validateUuid(position.id(), true, location + "/id", issues);
			validateUuid(position.managerPositionId(), false, location + "/managerPositionId", issues);
			validateRequiredName(position.jobRole(), location + "/jobRole", issues);
			validateOptionalName(position.team(), location + "/team", issues);
			validateOptionalEmail(position.occupantEmail(), location + "/occupantEmail", issues);
			if (validName(position.jobRole()) && !roles.contains(normalizedKey(position.jobRole()))) {
				issues.add(issue(OrganisationImportIssueCode.JOB_ROLE_NOT_FOUND, location + "/jobRole"));
			}
			if (validName(position.team()) && !teams.contains(normalizedKey(position.team()))) {
				issues.add(issue(OrganisationImportIssueCode.TEAM_NOT_FOUND, location + "/team"));
			}
			if (validUuid(position.id())) {
				UUID id = UUID.fromString(position.id());
				ids.computeIfAbsent(id, ignored -> new ArrayList<>()).add(index);
				managers.remove(id);
				if (validUuid(position.managerPositionId())) managers.put(id, UUID.fromString(position.managerPositionId()));
			}
			if (validEmail(position.occupantEmail())) {
				String email = EmailAddress.of(position.occupantEmail()).value();
				occupants.computeIfAbsent(email, ignored -> new ArrayList<>()).add(index);
				if (!people.contains(email)) issues.add(issue(OrganisationImportIssueCode.OCCUPANT_NOT_FOUND, location + "/occupantEmail"));
			}
		}
		duplicatePositionValues(ids, "id", OrganisationImportIssueCode.DUPLICATE_POSITION_ID, issues);
		duplicatePositionValues(occupants, "occupantEmail", OrganisationImportIssueCode.DUPLICATE_OCCUPANT, issues);
		for (int index = 0; index < document.positions().size(); index++) {
			var position = document.positions().get(index);
			String location = "/positions/" + index + "/managerPositionId";
			if (!validUuid(position.managerPositionId())) continue;
			UUID manager = UUID.fromString(position.managerPositionId());
			if (!ids.containsKey(manager)) issues.add(issue(OrganisationImportIssueCode.MANAGER_NOT_FOUND, location));
			if (validUuid(position.id()) && UUID.fromString(position.id()).equals(manager)) {
				issues.add(issue(OrganisationImportIssueCode.SELF_MANAGER, location));
			}
		}
		// Iterative traversal is bounded by the 1,000-position contract, including a deep chain.
		Set<UUID> completed = new HashSet<>();
		for (UUID start : ids.keySet()) {
			Set<UUID> path = new HashSet<>();
			UUID current = start;
			while (current != null && !completed.contains(current) && path.add(current)) current = managers.get(current);
			if (current != null && path.contains(current) && !current.equals(managers.get(current))) {
				issues.add(issue(OrganisationImportIssueCode.REPORTING_CYCLE, "/positions"));
			}
			completed.addAll(path);
		}
	}

	private static <T> void duplicatePositionValues(Map<T, List<Integer>> values, String field,
			OrganisationImportIssueCode code, List<OrganisationImportIssue> issues) {
		values.values().stream().filter(indexes -> indexes.size() > 1).flatMap(List::stream).sorted()
				.forEach(index -> issues.add(issue(code, "/positions/" + index + "/" + field)));
	}

	private static boolean validUuid(String value) {
		return value != null && UUID_SYNTAX.matcher(value).matches();
	}

	private static void validateUuid(String value, boolean required, String location, List<OrganisationImportIssue> issues) {
		if (value == null) {
			if (required) issues.add(issue(OrganisationImportIssueCode.REQUIRED_VALUE, location));
		} else if (!validUuid(value)) {
			issues.add(issue(OrganisationImportIssueCode.INVALID_POSITION_ID, location));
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
