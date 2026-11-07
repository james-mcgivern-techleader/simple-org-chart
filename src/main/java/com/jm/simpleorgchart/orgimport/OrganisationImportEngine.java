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
			OrganisationImportReference manager = null;
			if (entry.managerEmail() != null && !hasIssue(issues, location + "/managerEmail")) {
				manager = personEmails.get(EmailAddress.of(entry.managerEmail()).value());
				if (manager == null) issues.add(issue(OrganisationImportIssueCode.MANAGER_NOT_FOUND, location + "/managerEmail"));
				else if (manager.equals(personEmails.get(email.value()))) {
					issues.add(issue(OrganisationImportIssueCode.SELF_MANAGER, location + "/managerEmail"));
				}
			}
			if (hasRowIssue(issues, location)) continue;
			var person = new ProposedOrganisationPerson(personEmails.get(email.value()), index, entry.fullName().strip(), email,
					manager, optionalReference(teamNames, entry.team()), roleNames.get(normalizedKey(entry.jobRole())),
					SupplierNames.normalize(entry.supplierName()), entry.administrator() ? Set.of(USER, ADMIN) : Set.of(USER),
					old == null ? UserOnboardingState.PROFILE_PENDING : old.onboardingState());
			resolved.put(index, person);
			finalPeople.put(person.reference(), person);
			actions.put(index, old == null ? OrganisationPersonAction.CREATE
					: person.equals(ProposedOrganisationPerson.retained(old, index)) ? OrganisationPersonAction.NO_CHANGES
					: OrganisationPersonAction.REPLACE);
		}
		validateGraph(finalPeople, issues);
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
				List.copyOf(finalPeople.values()));
		var reviewInput = new OrganisationImportEvaluation.ReviewInput(document, plan, resolved, actions, state, snapshot);
		var review = new OrganisationImportReviewFactory().create(reviewInput, issues);
		if (!issues.isEmpty()) return new OrganisationImportEvaluation.Rejected(issues, review);
		var proposal = new OrganisationImportProposal(actorId, snapshot, plan.teamsToCreate(), plan.teamColourUpdates(),
				plan.jobRolesToCreate(), selected(resolved, actions, OrganisationPersonAction.CREATE),
				selected(resolved, actions, OrganisationPersonAction.REPLACE), selected(resolved, actions, OrganisationPersonAction.SKIP),
				selected(resolved, actions, OrganisationPersonAction.NO_CHANGES), state);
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

	private static void validateGraph(Map<OrganisationImportReference, ProposedOrganisationPerson> people,
			List<OrganisationImportIssue> issues) {
		for (var person : people.values()) {
			if (person.manager() != null && !people.containsKey(person.manager())) {
				issues.add(issue(OrganisationImportIssueCode.MANAGER_NOT_FOUND,
						person.sourceIndex() == null ? null : "/people/" + person.sourceIndex() + "/managerEmail"));
			}
		}
		Set<OrganisationImportReference> completed = new HashSet<>();
		for (var start : people.keySet()) {
			Set<OrganisationImportReference> path = new java.util.LinkedHashSet<>();
			var current = start;
			while (current != null && !completed.contains(current) && path.add(current)) {
				var person = people.get(current);
				if (person == null) break;
				current = person.manager();
			}
			if (current != null && path.contains(current)) {
				// Report the actual cycle members, excluding people whose paths merely lead into it.
				var member = current;
				do {
					var person = people.get(member);
					if (person == null) break;
					issues.add(issue(OrganisationImportIssueCode.REPORTING_CYCLE,
							person.sourceIndex() == null ? null : "/people/" + person.sourceIndex() + "/managerEmail"));
					member = person.manager();
				} while (member != null && !member.equals(current));
			}
			completed.addAll(path);
		}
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
