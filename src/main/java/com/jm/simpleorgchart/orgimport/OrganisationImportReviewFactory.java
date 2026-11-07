package com.jm.simpleorgchart.orgimport;

import static com.jm.simpleorgchart.orgimport.OrganisationDocumentValidator.normalizedKey;
import static com.jm.simpleorgchart.orgimport.ProposedOrganisationPerson.existing;
import static com.jm.simpleorgchart.user.UserRole.ADMIN;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.SupplierNames;

/** Projects only validated values and fixed diagnostics; internal references and raw invalid fields stay internal. */
public final class OrganisationImportReviewFactory {

	public enum CatalogueAction { CREATE, REUSE, UPDATE, CONFLICT, INVALID }
	public enum OverwriteField { FULL_NAME, TEAM, JOB_ROLE, MANAGER, SUPPLIER, ADMINISTRATOR }

	public record PersonValues(String fullName, String email, String jobRole, String team, String managerEmail,
			String supplierName, Boolean administrator) { }
	public record PersonRow(int sourceIndex, String location, OrganisationPersonAction action, PersonValues values,
			List<OverwriteField> overwriteFields, List<OrganisationImportIssue> issues) {
		public PersonRow { overwriteFields = List.copyOf(overwriteFields); issues = List.copyOf(issues); }
	}
	public record CatalogueRow(int sourceIndex, String location, CatalogueAction action, String name, String colour,
			String currentColour, List<OrganisationImportIssue> issues) {
		public CatalogueRow { issues = List.copyOf(issues); }
	}
	public record Review(List<CatalogueRow> teams, List<CatalogueRow> jobRoles, List<PersonRow> people,
			List<OrganisationImportIssue> issues, long proposedAdministratorCount) {
		public Review {
			teams = List.copyOf(teams); jobRoles = List.copyOf(jobRoles); people = List.copyOf(people); issues = List.copyOf(issues);
		}
	}

	public Review create(OrganisationImportEvaluation evaluation) {
		return evaluation.review();
	}

	Review create(OrganisationImportEvaluation.ReviewInput input, List<OrganisationImportIssue> evaluationIssues) {
		var semanticIssues = new OrganisationDocumentValidator().validate(input.document());
		var teamNames = input.expectedState().teams().stream().collect(Collectors.toMap(
				OrganisationImportProposal.TeamState::reference, OrganisationImportProposal.TeamState::name));
		var roleNames = input.expectedState().jobRoles().stream().collect(Collectors.toMap(
				OrganisationImportProposal.JobRoleState::reference, OrganisationImportProposal.JobRoleState::name));
		var emails = input.expectedState().people().stream().collect(Collectors.toMap(
				ProposedOrganisationPerson::reference, person -> person.email().value()));
		var baseline = input.baseline().snapshot().people().stream().collect(Collectors.toMap(
				person -> existing(person.id()), Function.identity()));
		List<PersonRow> people = new ArrayList<>();
		for (int index = 0; index < input.document().people().size(); index++) {
			String location = "/people/" + index;
			var issues = rowIssues(evaluationIssues, location);
			var person = input.people().get(index);
			var action = issues.isEmpty() ? input.actions().get(index) : OrganisationPersonAction.INVALID;
			PersonValues values = person == null ? partialValues(input.document().people().get(index), location,
					semanticIssues, teamNames, roleNames, emails)
					: new PersonValues(person.fullName(), person.email().value(), roleNames.get(person.jobRole()),
							teamNames.get(person.team()), emails.get(person.manager()), person.supplierName(), person.roles().contains(ADMIN));
			List<OverwriteField> overwrites = person != null && input.actions().get(index) == OrganisationPersonAction.REPLACE
					? overwrites(person, baseline.get(person.reference())) : List.of();
			people.add(new PersonRow(index, location, action, values, overwrites, issues));
		}
		return new Review(teamRows(input, evaluationIssues, semanticIssues), roleRows(input, evaluationIssues, semanticIssues),
				people, evaluationIssues, input.expectedState().people().stream().filter(person -> person.roles().contains(ADMIN)).count());
	}

	private static List<CatalogueRow> teamRows(OrganisationImportEvaluation.ReviewInput input,
			List<OrganisationImportIssue> issues, List<OrganisationImportIssue> semanticIssues) {
		var plan = input.cataloguePlan();
		List<CatalogueRow> rows = new ArrayList<>();
		for (int index = 0; index < input.document().teams().size(); index++) {
			String location = "/teams/" + index;
			var entry = input.document().teams().get(index);
			String name = safe(entry.name(), location + "/name", semanticIssues);
			String colour = safe(entry.colour(), location + "/colour", semanticIssues);
			if (colour != null) colour = OrganisationDocumentValidator.normalizedColour(colour);
			String currentColour = null;
			CatalogueAction action = CatalogueAction.INVALID;
			for (var team : plan.teamsToCreate()) if (team.sourceIndex() == index) { action = CatalogueAction.CREATE; name = team.name(); colour = team.colour(); }
			for (var team : plan.reusedTeams()) if (team.sourceIndex() == index) { action = CatalogueAction.REUSE; name = team.name(); colour = team.colour(); }
			for (var team : plan.teamColourUpdates()) if (team.sourceIndex() == index) { action = CatalogueAction.UPDATE; name = team.name(); colour = team.colour(); }
			if (name != null) {
				for (var current : input.baseline().snapshot().teams()) {
					if (normalizedKey(current.name()).equals(normalizedKey(name))) currentColour = OrganisationDocumentValidator.normalizedColour(current.colour());
				}
				for (var conflict : plan.teamColourConflicts()) {
					if (normalizedKey(conflict.teamName()).equals(normalizedKey(name))) {
						action = CatalogueAction.CONFLICT; name = conflict.teamName(); colour = conflict.importedColour();
					}
				}
			}
			rows.add(new CatalogueRow(index, location, action, name, colour, currentColour, rowIssues(issues, location)));
		}
		return rows;
	}

	private static List<CatalogueRow> roleRows(OrganisationImportEvaluation.ReviewInput input,
			List<OrganisationImportIssue> issues, List<OrganisationImportIssue> semanticIssues) {
		List<CatalogueRow> rows = new ArrayList<>();
		for (int index = 0; index < input.document().jobRoles().size(); index++) {
			String location = "/jobRoles/" + index;
			String name = safe(input.document().jobRoles().get(index).name(), location + "/name", semanticIssues);
			CatalogueAction action = CatalogueAction.INVALID;
			for (var role : input.cataloguePlan().jobRolesToCreate()) if (role.sourceIndex() == index) { action = CatalogueAction.CREATE; name = role.name(); }
			for (var role : input.cataloguePlan().reusedJobRoles()) if (role.sourceIndex() == index) { action = CatalogueAction.REUSE; name = role.name(); }
			rows.add(new CatalogueRow(index, location, action, name, null, null, rowIssues(issues, location)));
		}
		return rows;
	}

	private static PersonValues partialValues(OrganisationDocumentV1.PersonEntry entry, String location,
			List<OrganisationImportIssue> semanticIssues, Map<OrganisationImportReference, String> teams,
			Map<OrganisationImportReference, String> roles, Map<OrganisationImportReference, String> emails) {
		String email = safe(entry.email(), location + "/email", semanticIssues);
		String manager = safe(entry.managerEmail(), location + "/managerEmail", semanticIssues);
		String supplier = safe(entry.supplierName(), location + "/supplierName", semanticIssues);
		String resolvedManager = manager == null ? null : EmailAddress.of(manager).value();
		return new PersonValues(safe(entry.fullName(), location + "/fullName", semanticIssues),
				email == null ? null : EmailAddress.of(email).value(),
				resolvedName(roles, safe(entry.jobRole(), location + "/jobRole", semanticIssues)),
				resolvedName(teams, safe(entry.team(), location + "/team", semanticIssues)),
				emails.containsValue(resolvedManager) ? resolvedManager : null,
				SupplierNames.normalize(supplier), entry.administrator());
	}

	private static List<OverwriteField> overwrites(ProposedOrganisationPerson person, OrganisationDataSnapshot.PersonSnapshot before) {
		List<OverwriteField> fields = new ArrayList<>();
		if (!person.fullName().equals(before.fullName())) fields.add(OverwriteField.FULL_NAME);
		if (!Objects.equals(person.team(), existing(before.teamId()))) fields.add(OverwriteField.TEAM);
		if (!Objects.equals(person.jobRole(), existing(before.jobRoleId()))) fields.add(OverwriteField.JOB_ROLE);
		if (!Objects.equals(person.manager(), existing(before.managerId()))) fields.add(OverwriteField.MANAGER);
		if (!Objects.equals(person.supplierName(), before.supplierName())) fields.add(OverwriteField.SUPPLIER);
		if (person.roles().contains(ADMIN) != before.roles().contains(ADMIN)) fields.add(OverwriteField.ADMINISTRATOR);
		return fields;
	}
	private static String resolvedName(Map<OrganisationImportReference, String> names, String name) {
		return name == null ? null : names.values().stream().filter(value -> normalizedKey(value).equals(normalizedKey(name))).findFirst().orElse(null);
	}
	private static String safe(String value, String location, List<OrganisationImportIssue> issues) {
		return value == null || issues.stream().anyMatch(issue -> location.equals(issue.location()) && switch (issue.code()) {
			case DUPLICATE_TEAM_NAME, DUPLICATE_JOB_ROLE_NAME, DUPLICATE_PERSON_EMAIL -> false;
			default -> true;
		}) ? null : value.strip();
	}
	private static List<OrganisationImportIssue> rowIssues(List<OrganisationImportIssue> issues, String location) {
		return issues.stream().filter(issue -> issue.location() != null && (issue.location().equals(location) || issue.location().startsWith(location + "/"))).toList();
	}
}
