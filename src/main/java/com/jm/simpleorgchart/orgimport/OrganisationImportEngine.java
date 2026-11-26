package com.jm.simpleorgchart.orgimport;

import static com.jm.simpleorgchart.orgimport.OrganisationDocumentValidator.normalizedKey;
import static com.jm.simpleorgchart.orgimport.ProposedOrganisationPerson.existing;
import static com.jm.simpleorgchart.user.UserRole.ADMIN;
import static com.jm.simpleorgchart.user.UserRole.USER;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.SupplierNames;
import com.jm.simpleorgchart.user.UserOnboardingState;

/** Pure merge evaluation. Existing records omitted from the document remain in the expected state. */
public final class OrganisationImportEngine {

	public OrganisationImportEvaluation evaluate(UUID actorId, OrganisationDocumentV1 document,
			OrganisationExistingEmailStrategy strategy, Map<String, TeamColourDecision> resolutions,
			RevisionedOrganisationDataSnapshot snapshot) {
		Objects.requireNonNull(actorId, "Actor is required");
		Objects.requireNonNull(strategy, "Existing email strategy is required");
		Objects.requireNonNull(snapshot, "Snapshot is required");
		var plan = new OrganisationCatalogueMergePlanner().plan(document, snapshot.snapshot(), resolutions);
		List<OrganisationImportIssue> issues = new ArrayList<>(plan.issues());
		for (var conflict : plan.teamColourConflicts()) {
			for (int index = 0; index < document.teams().size(); index++) {
				String name = document.teams().get(index).name();
				if (name != null && normalizedKey(name).equals(normalizedKey(conflict.teamName()))) {
					issues.add(issue(OrganisationImportIssueCode.TEAM_COLOUR_RESOLUTION_REQUIRED, "/teams/" + index + "/colour"));
				}
			}
		}
		var teams = teams(snapshot.snapshot(), plan);
		var jobRoles = jobRoles(snapshot.snapshot(), plan);
		Map<String, OrganisationImportReference> teamNames = new HashMap<>();
		teams.values().forEach(team -> teamNames.put(normalizedKey(team.name()), team.reference()));
		Map<String, OrganisationImportReference> roleNames = new HashMap<>();
		jobRoles.values().forEach(role -> roleNames.put(normalizedKey(role.name()), role.reference()));
		Map<String, OrganisationDataSnapshot.PersonSnapshot> existingPeople = new HashMap<>();
		Map<String, OrganisationImportReference> personEmails = new HashMap<>();
		Map<OrganisationImportReference, ProposedOrganisationPerson> finalPeople = new LinkedHashMap<>();
		for (var person : snapshot.snapshot().people()) {
			existingPeople.put(person.email().value(), person);
			personEmails.put(person.email().value(), existing(person.id()));
			finalPeople.put(existing(person.id()), ProposedOrganisationPerson.retained(person, null));
		}
		for (int index = 0; index < document.people().size(); index++) {
			if (!hasIssue(issues, "/people/" + index + "/email")) {
				String email = EmailAddress.of(document.people().get(index).email()).value();
				personEmails.putIfAbsent(email, new OrganisationImportReference.Proposed(email));
			}
		}

		Map<Integer, ProposedOrganisationPerson> resolved = new LinkedHashMap<>();
		Map<Integer, OrganisationPersonAction> actions = new LinkedHashMap<>();
		for (int index = 0; index < document.people().size(); index++) {
			var entry = document.people().get(index);
			String location = "/people/" + index;
			actions.put(index, OrganisationPersonAction.INVALID);
			if (hasIssue(issues, location + "/email")) continue;
			EmailAddress email = EmailAddress.of(entry.email());
			var old = existingPeople.get(email.value());
			if (old != null && strategy == OrganisationExistingEmailStrategy.ERROR) {
				issues.add(issue(OrganisationImportIssueCode.EMAIL_ALREADY_EXISTS, location + "/email"));
			}
			if (old != null && strategy == OrganisationExistingEmailStrategy.SKIP) {
				if (!hasRowIssue(issues, location)) {
					var person = ProposedOrganisationPerson.retained(old, index);
					resolved.put(index, person);
					finalPeople.put(person.reference(), person);
					actions.put(index, OrganisationPersonAction.SKIP);
				}
				continue;
			}
			if (hasRowIssue(issues, location)) continue;
			var person = new ProposedOrganisationPerson(personEmails.get(email.value()), index, entry.fullName(), email,
					SupplierNames.normalize(entry.supplierName()), entry.administrator() ? Set.of(USER, ADMIN) : Set.of(USER),
					old == null ? UserOnboardingState.PROFILE_PENDING : old.onboardingState());
			resolved.put(index, person);
			finalPeople.put(person.reference(), person);
			actions.put(index, old == null ? OrganisationPersonAction.CREATE
					: person.equals(ProposedOrganisationPerson.retained(old, index)) ? OrganisationPersonAction.NO_CHANGES
					: OrganisationPersonAction.REPLACE);
		}
		Map<UUID, ProposedOrganisationPosition> finalPositions = new LinkedHashMap<>();
		snapshot.snapshot().positions().forEach(position -> finalPositions.put(position.id(), ProposedOrganisationPosition.retained(position, null)));
		Map<Integer, ProposedOrganisationPosition> resolvedPositions = new LinkedHashMap<>();
		Map<Integer, OrganisationPositionAction> positionActions = new LinkedHashMap<>();
		for (int index = 0; index < document.positions().size(); index++) {
			String location = "/positions/" + index;
			positionActions.put(index, OrganisationPositionAction.INVALID);
			if (hasRowIssue(issues, location)) continue;
			var entry = document.positions().get(index);
			UUID id = UUID.fromString(entry.id());
			var position = new ProposedOrganisationPosition(id, index,
					entry.managerPositionId() == null ? null : UUID.fromString(entry.managerPositionId()),
					optionalReference(teamNames, entry.team()), roleNames.get(normalizedKey(entry.jobRole())),
					entry.occupantEmail() == null ? null : personEmails.get(EmailAddress.of(entry.occupantEmail()).value()));
			var before = finalPositions.get(id);
			resolvedPositions.put(index, position);
			finalPositions.put(id, position);
			positionActions.put(index, before == null ? OrganisationPositionAction.CREATE
					: before.hasSameValues(position) ? OrganisationPositionAction.NO_CHANGES : OrganisationPositionAction.UPDATE);
		}
		validatePositions(finalPositions, finalPeople, teams.keySet(), jobRoles.keySet(), issues);
		for (var count : List.of(Map.entry("/people", finalPeople.size()), Map.entry("/positions", finalPositions.size()),
				Map.entry("/teams", teams.size()), Map.entry("/jobRoles", jobRoles.size()))) {
			if (count.getValue() > OrganisationJsonLimits.MAX_ARRAY_ENTRIES) issues.add(issue(OrganisationImportIssueCode.TOO_MANY_ENTRIES, count.getKey()));
		}
		var actorBefore = snapshot.snapshot().people().stream().filter(person -> person.id().equals(actorId)).findFirst();
		var actorAfter = finalPeople.get(existing(actorId));
		if (actorBefore.isPresent() && actorBefore.get().roles().contains(ADMIN) && !actorAfter.roles().contains(ADMIN)) {
			issues.add(issue(OrganisationImportIssueCode.SELF_ADMIN_CHANGE_NOT_ALLOWED,
					"/people/" + actorAfter.sourceIndex() + "/administrator"));
		}
		if (finalPeople.values().stream().noneMatch(person -> person.roles().contains(ADMIN))) {
			issues.add(issue(OrganisationImportIssueCode.ADMINISTRATOR_REQUIRED, null));
		}
		var state = new OrganisationImportProposal.ExpectedState(List.copyOf(teams.values()), List.copyOf(jobRoles.values()),
				List.copyOf(finalPeople.values()), List.copyOf(finalPositions.values()));
		var reviewInput = new OrganisationImportEvaluation.ReviewInput(document, plan, resolved, actions, resolvedPositions, positionActions, state, snapshot);
		var review = new OrganisationImportReviewFactory().create(reviewInput, issues);
		if (!issues.isEmpty()) return new OrganisationImportEvaluation.Rejected(issues, review);
		var proposal = new OrganisationImportProposal(actorId, snapshot, plan.teamsToCreate(), plan.teamColourUpdates(),
				plan.jobRolesToCreate(), selected(resolved, actions, OrganisationPersonAction.CREATE),
				selected(resolved, actions, OrganisationPersonAction.REPLACE), selected(resolved, actions, OrganisationPersonAction.SKIP),
				selected(resolved, actions, OrganisationPersonAction.NO_CHANGES),
				selectedPositions(resolvedPositions, positionActions, OrganisationPositionAction.CREATE),
				selectedPositions(resolvedPositions, positionActions, OrganisationPositionAction.UPDATE),
				selectedPositions(resolvedPositions, positionActions, OrganisationPositionAction.NO_CHANGES), state);
		return new OrganisationImportEvaluation.Accepted(proposal, review);
	}

	private static Map<OrganisationImportReference, OrganisationImportProposal.TeamState> teams(
			OrganisationDataSnapshot snapshot, OrganisationCataloguePlan plan) {
		Map<OrganisationImportReference, OrganisationImportProposal.TeamState> teams = new LinkedHashMap<>();
		snapshot.teams().forEach(team -> teams.put(existing(team.id()),
				new OrganisationImportProposal.TeamState(existing(team.id()), team.name(), team.colour())));
		for (var team : plan.teamsToCreate()) teams.put(team.reference(), new OrganisationImportProposal.TeamState(team.reference(), team.name(), team.colour()));
		for (var team : plan.teamColourUpdates()) teams.put(team.reference(), new OrganisationImportProposal.TeamState(team.reference(), team.name(), team.colour()));
		return teams;
	}

	private static Map<OrganisationImportReference, OrganisationImportProposal.JobRoleState> jobRoles(
			OrganisationDataSnapshot snapshot, OrganisationCataloguePlan plan) {
		Map<OrganisationImportReference, OrganisationImportProposal.JobRoleState> roles = new LinkedHashMap<>();
		snapshot.jobRoles().forEach(role -> roles.put(existing(role.id()), new OrganisationImportProposal.JobRoleState(existing(role.id()), role.name())));
		for (var role : plan.jobRolesToCreate()) roles.put(role.reference(), new OrganisationImportProposal.JobRoleState(role.reference(), role.name()));
		return roles;
	}

	private static void validatePositions(Map<UUID, ProposedOrganisationPosition> positions,
			Map<OrganisationImportReference, ProposedOrganisationPerson> people, Set<OrganisationImportReference> teams,
			Set<OrganisationImportReference> roles, List<OrganisationImportIssue> issues) {
		Set<OrganisationImportReference> occupants = new HashSet<>();
		for (var position : positions.values()) {
			String location = position.sourceIndex() == null ? null : "/positions/" + position.sourceIndex();
			if (position.managerPositionId() != null && !positions.containsKey(position.managerPositionId()))
				issues.add(issue(OrganisationImportIssueCode.MANAGER_NOT_FOUND, location));
			if (position.team() != null && !teams.contains(position.team())) issues.add(issue(OrganisationImportIssueCode.TEAM_NOT_FOUND, location));
			if (position.jobRole() == null || !roles.contains(position.jobRole())) issues.add(issue(OrganisationImportIssueCode.JOB_ROLE_NOT_FOUND, location));
			if (position.occupant() != null) {
				if (!people.containsKey(position.occupant())) issues.add(issue(OrganisationImportIssueCode.OCCUPANT_NOT_FOUND, location));
				if (!occupants.add(position.occupant())) issues.add(issue(OrganisationImportIssueCode.DUPLICATE_OCCUPANT, location));
			}
		}
		for (var person : people.values()) {
			if (person.onboardingState() != UserOnboardingState.PROVISIONED && !occupants.contains(person.reference()))
				issues.add(issue(OrganisationImportIssueCode.PERSON_POSITION_REQUIRED,
					person.sourceIndex() == null ? null : "/people/" + person.sourceIndex()));
		}
		Set<UUID> completed = new HashSet<>();
		for (UUID start : positions.keySet()) {
			Set<UUID> path = new HashSet<>();
			UUID current = start;
			while (current != null && positions.containsKey(current) && !completed.contains(current) && path.add(current))
				current = positions.get(current).managerPositionId();
			if (current != null && path.contains(current)) issues.add(issue(OrganisationImportIssueCode.REPORTING_CYCLE, "/positions"));
			completed.addAll(path);
		}
	}
	private static List<ProposedOrganisationPosition> selectedPositions(Map<Integer, ProposedOrganisationPosition> positions,
			Map<Integer, OrganisationPositionAction> actions, OrganisationPositionAction action) {
		return positions.entrySet().stream().filter(entry -> actions.get(entry.getKey()) == action).map(Map.Entry::getValue).toList();
	}

	private static List<ProposedOrganisationPerson> selected(Map<Integer, ProposedOrganisationPerson> people,
			Map<Integer, OrganisationPersonAction> actions, OrganisationPersonAction action) {
		return people.entrySet().stream().filter(entry -> actions.get(entry.getKey()) == action).map(Map.Entry::getValue).toList();
	}
	private static OrganisationImportReference optionalReference(Map<String, OrganisationImportReference> values, String name) {
		return name == null || name.isBlank() ? null : values.get(normalizedKey(name));
	}
	private static boolean hasIssue(List<OrganisationImportIssue> issues, String location) {
		return issues.stream().anyMatch(issue -> location.equals(issue.location()));
	}
	private static boolean hasRowIssue(List<OrganisationImportIssue> issues, String location) {
		return issues.stream().anyMatch(issue -> issue.location() != null && issue.location().startsWith(location + "/"));
	}
	private static OrganisationImportIssue issue(OrganisationImportIssueCode code, String location) {
		return new OrganisationImportIssue(code, location);
	}
}
