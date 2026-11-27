package com.jm.simpleorgchart.orgimport;

import static com.jm.simpleorgchart.orgimport.OrganisationDocumentValidator.normalizedKey;
import static com.jm.simpleorgchart.orgimport.ProposedOrganisationPerson.existing;
import static com.jm.simpleorgchart.user.UserRole.ADMIN;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.SupplierNames;

import io.swagger.v3.oas.annotations.media.Schema;

/** Projects only validated values and fixed diagnostics; internal references and raw invalid fields stay internal. */
public final class OrganisationImportReviewFactory {

	public enum CatalogueAction { CREATE, REUSE, UPDATE, CONFLICT, INVALID }
	public enum OverwriteField { FULL_NAME, SUPPLIER, ADMINISTRATOR }

	@Schema(name = "OrganisationImportPersonValues")
	public record PersonValues(
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) String fullName,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) String email,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) String supplierName,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) Boolean administrator) { }
	@Schema(name = "OrganisationImportPersonRow")
	public record PersonRow(
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") int sourceIndex,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String location,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) OrganisationPersonAction action,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) PersonValues values,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<OverwriteField> overwriteFields,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<OrganisationImportIssue> issues) {
		public PersonRow { overwriteFields = List.copyOf(overwriteFields); issues = List.copyOf(issues); }
	}
	@Schema(name = "OrganisationImportCatalogueRow")
	public record CatalogueRow(
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") int sourceIndex,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String location,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) CatalogueAction action,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) String name,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true, pattern = "^#[0-9a-fA-F]{6}$") String colour,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true, pattern = "^#[0-9a-fA-F]{6}$") String currentColour,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<OrganisationImportIssue> issues) {
		public CatalogueRow { issues = List.copyOf(issues); }
	}
	@Schema(name = "OrganisationImportPositionValues")
	public record PositionValues(
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) java.util.UUID id,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) String jobRole,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) String team,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) java.util.UUID managerPositionId,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) String occupantEmail,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) String occupantName,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean vacant) { }
	@Schema(name = "OrganisationImportPositionRow")
	public record PositionRow(
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") int sourceIndex,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String location,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) OrganisationPositionAction action,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) PositionValues before,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) PositionValues after,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean occupancyChanged,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<OrganisationImportIssue> issues) {
		public PositionRow { issues = List.copyOf(issues); }
	}
	public record Review(
		List<CatalogueRow> teams,
		List<CatalogueRow> jobRoles,
		List<PersonRow> people,
		List<PositionRow> positions,
		List<OrganisationImportIssue> issues,
		long proposedAdministratorCount,
		long proposedVacantPositionCount) {
		public Review {
			teams = List.copyOf(teams); jobRoles = List.copyOf(jobRoles); people = List.copyOf(people); positions = List.copyOf(positions); issues = List.copyOf(issues);
		}
	}

	public Review create(OrganisationImportEvaluation evaluation) {
		return evaluation.review();
	}

	Review create(OrganisationImportEvaluation.ReviewInput input, List<OrganisationImportIssue> evaluationIssues) {
		var semanticIssues = new OrganisationDocumentValidator().validate(input.document(), input.baseline().snapshot());
		var baseline = input.baseline().snapshot().people().stream().collect(Collectors.toMap(
				person -> existing(person.id()), Function.identity()));
		List<PersonRow> people = new ArrayList<>();
		for (int index = 0; index < input.document().people().size(); index++) {
			String location = "/people/" + index;
			var issues = rowIssues(evaluationIssues, location);
			var person = input.people().get(index);
			var action = issues.isEmpty() ? input.actions().get(index) : OrganisationPersonAction.INVALID;
			PersonValues values = person == null ? partialValues(input.document().people().get(index), location,
					semanticIssues)
					: new PersonValues(person.fullName(), person.email().value(), person.supplierName(), person.roles().contains(ADMIN));
			List<OverwriteField> overwrites = person != null && input.actions().get(index) == OrganisationPersonAction.REPLACE
					? overwrites(person, baseline.get(person.reference())) : List.of();
			people.add(new PersonRow(index, location, action, values, overwrites, issues));
		}
		return new Review(teamRows(input, evaluationIssues, semanticIssues), roleRows(input, evaluationIssues, semanticIssues),
				people, positionRows(input, evaluationIssues), evaluationIssues, input.expectedState().people().stream().filter(person -> person.roles().contains(ADMIN)).count(),
				input.expectedState().positions().stream().filter(position -> position.occupant() == null).count());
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
			List<OrganisationImportIssue> semanticIssues) {
		String email = safe(entry.email(), location + "/email", semanticIssues);
		String supplier = safe(entry.supplierName(), location + "/supplierName", semanticIssues);
		return new PersonValues(safe(entry.fullName(), location + "/fullName", semanticIssues),
				email == null ? null : EmailAddress.of(email).value(), SupplierNames.normalize(supplier), entry.administrator());
	}

	private static List<OverwriteField> overwrites(ProposedOrganisationPerson person, OrganisationDataSnapshot.PersonSnapshot before) {
		List<OverwriteField> fields = new ArrayList<>();
		if (!person.fullName().equals(before.fullName())) fields.add(OverwriteField.FULL_NAME);
		if (!Objects.equals(person.supplierName(), before.supplierName())) fields.add(OverwriteField.SUPPLIER);
		if (person.roles().contains(ADMIN) != before.roles().contains(ADMIN)) fields.add(OverwriteField.ADMINISTRATOR);
		return fields;
	}
	private static List<PositionRow> positionRows(OrganisationImportEvaluation.ReviewInput input, List<OrganisationImportIssue> issues) {
		var baseline = input.baseline().snapshot().positions().stream().collect(Collectors.toMap(OrganisationDataSnapshot.PositionSnapshot::id, Function.identity()));
		List<PositionRow> rows = new ArrayList<>();
		for (int index = 0; index < input.document().positions().size(); index++) {
			String location = "/positions/" + index;
			var rowIssues = rowIssues(issues, location);
			var position = input.positions().get(index);
			var old = position == null ? null : baseline.get(position.id());
			var before = old == null ? null : positionValues(ProposedOrganisationPosition.retained(old, null), input, true);
			var after = position == null ? null : positionValues(position, input, false);
			rows.add(new PositionRow(index, location, rowIssues.isEmpty() ? input.positionActions().get(index) : OrganisationPositionAction.INVALID,
					before, after, after != null && !Objects.equals(before == null ? null : before.occupantEmail(), after.occupantEmail()), rowIssues));
		}
		return rows;
	}
	private static PositionValues positionValues(ProposedOrganisationPosition position, OrganisationImportEvaluation.ReviewInput input, boolean before) {
		var state = input.expectedState();
		String role = state.jobRoles().stream().filter(r -> r.reference().equals(position.jobRole())).map(OrganisationImportProposal.JobRoleState::name).findFirst().orElse(null);
		String team = state.teams().stream().filter(t -> t.reference().equals(position.team())).map(OrganisationImportProposal.TeamState::name).findFirst().orElse(null);
		var people = before ? input.baseline().snapshot().people().stream().map(p -> ProposedOrganisationPerson.retained(p, null)).toList() : state.people();
		var occupant = people.stream().filter(p -> p.reference().equals(position.occupant())).findFirst().orElse(null);
		return new PositionValues(position.id(), role, team, position.managerPositionId(), occupant == null ? null : occupant.email().value(),
				occupant == null ? null : occupant.fullName(), position.occupant() == null);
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
