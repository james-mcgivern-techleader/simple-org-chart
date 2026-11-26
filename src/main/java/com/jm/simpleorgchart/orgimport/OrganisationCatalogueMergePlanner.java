package com.jm.simpleorgchart.orgimport;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/** Plans catalogue effects without assigning IDs or mutating the target organisation. */
public final class OrganisationCatalogueMergePlanner {

	private final OrganisationDocumentValidator validator;

	public OrganisationCatalogueMergePlanner() {
		this(new OrganisationDocumentValidator());
	}

	OrganisationCatalogueMergePlanner(OrganisationDocumentValidator validator) {
		this.validator = Objects.requireNonNull(validator, "Validator is required");
	}

	public OrganisationCataloguePlan plan(
			OrganisationDocumentV1 document,
			OrganisationDataSnapshot snapshot,
			Map<String, TeamColourDecision> resolutions) {
		Objects.requireNonNull(document, "Document is required");
		Objects.requireNonNull(snapshot, "Snapshot is required");
		Objects.requireNonNull(resolutions, "Team colour resolutions are required");

		List<OrganisationImportIssue> issues = new ArrayList<>(validator.validate(document, snapshot));
		Set<String> invalidLocations = issues.stream().map(OrganisationImportIssue::location)
				.filter(Objects::nonNull).collect(Collectors.toSet());
		Map<String, OrganisationDataSnapshot.TeamSnapshot> existingTeams = indexTeams(snapshot.teams());
		Map<String, OrganisationDataSnapshot.JobRoleSnapshot> existingJobRoles = indexJobRoles(snapshot.jobRoles());
		List<ProposedOrganisationTeam> teamsToCreate = new ArrayList<>();
		List<ProposedOrganisationTeam> reusedTeams = new ArrayList<>();
		List<ProposedOrganisationTeam> teamColourUpdates = new ArrayList<>();
		List<TeamColourConflict> conflicts = new ArrayList<>();
		List<ProposedOrganisationJobRole> jobRolesToCreate = new ArrayList<>();
		List<ProposedOrganisationJobRole> reusedJobRoles = new ArrayList<>();

		planTeams(document.teams(), existingTeams, resolutions, invalidLocations, teamsToCreate, reusedTeams,
				teamColourUpdates, conflicts);
		planJobRoles(document.jobRoles(), existingJobRoles, invalidLocations, jobRolesToCreate, reusedJobRoles);
		validatePositionReferences(document.positions(), existingTeams, existingJobRoles, document, invalidLocations, issues);

		return new OrganisationCataloguePlan(teamsToCreate, reusedTeams, teamColourUpdates, conflicts,
				jobRolesToCreate, reusedJobRoles, issues.stream().distinct().toList());
	}

	private static void planTeams(
			List<OrganisationDocumentV1.TeamEntry> teams,
			Map<String, OrganisationDataSnapshot.TeamSnapshot> existingTeams,
			Map<String, TeamColourDecision> resolutions,
			Set<String> invalidLocations,
			List<ProposedOrganisationTeam> teamsToCreate,
			List<ProposedOrganisationTeam> reusedTeams,
			List<ProposedOrganisationTeam> teamColourUpdates,
			List<TeamColourConflict> conflicts) {
		for (int index = 0; index < teams.size(); index++) {
			String location = "/teams/" + index;
			if (invalidLocations.contains(location + "/name") || invalidLocations.contains(location + "/colour")) {
				continue;
			}
			OrganisationDocumentV1.TeamEntry team = teams.get(index);
			String key = OrganisationDocumentValidator.normalizedKey(team.name());
			String importedColour = OrganisationDocumentValidator.normalizedColour(team.colour());
			OrganisationDataSnapshot.TeamSnapshot existing = existingTeams.get(key);
			if (existing == null) {
				teamsToCreate.add(new ProposedOrganisationTeam(new OrganisationImportReference.Proposed(key),
						team.name().strip(), importedColour, index));
				continue;
			}

			String currentColour = OrganisationDocumentValidator.normalizedColour(existing.colour());
			OrganisationImportReference.Existing reference = new OrganisationImportReference.Existing(existing.id());
			if (currentColour.equals(importedColour)) {
				reusedTeams.add(new ProposedOrganisationTeam(reference, existing.name(), currentColour, index));
				continue;
			}
			TeamColourConflict conflict = new TeamColourConflict(existing.name(), currentColour, importedColour);
			TeamColourDecision decision = resolutions.get(key);
			TeamColourResolution resolution = decision != null && decision.matches(conflict) ? decision.resolution() : null;
			if (resolution == TeamColourResolution.KEEP_CURRENT) {
				reusedTeams.add(new ProposedOrganisationTeam(reference, existing.name(), currentColour, index));
			} else if (resolution == TeamColourResolution.USE_IMPORTED) {
				teamColourUpdates.add(new ProposedOrganisationTeam(reference, existing.name(), importedColour, index));
			} else {
				conflicts.add(conflict);
			}
		}
	}

	private static void planJobRoles(
			List<OrganisationDocumentV1.JobRoleEntry> jobRoles,
			Map<String, OrganisationDataSnapshot.JobRoleSnapshot> existingJobRoles,
			Set<String> invalidLocations,
			List<ProposedOrganisationJobRole> jobRolesToCreate,
			List<ProposedOrganisationJobRole> reusedJobRoles) {
		for (int index = 0; index < jobRoles.size(); index++) {
			if (invalidLocations.contains("/jobRoles/" + index + "/name")) {
				continue;
			}
			String name = jobRoles.get(index).name();
			String key = OrganisationDocumentValidator.normalizedKey(name);
			OrganisationDataSnapshot.JobRoleSnapshot existing = existingJobRoles.get(key);
			if (existing == null) {
				jobRolesToCreate.add(new ProposedOrganisationJobRole(new OrganisationImportReference.Proposed(key),
						name.strip(), index));
			} else {
				reusedJobRoles.add(new ProposedOrganisationJobRole(new OrganisationImportReference.Existing(existing.id()),
						existing.name(), index));
			}
		}
	}

	private static void validatePositionReferences(
			List<OrganisationDocumentV1.PositionEntry> people,
			Map<String, OrganisationDataSnapshot.TeamSnapshot> existingTeams,
			Map<String, OrganisationDataSnapshot.JobRoleSnapshot> existingJobRoles,
			OrganisationDocumentV1 document,
			Set<String> invalidLocations,
			List<OrganisationImportIssue> issues) {
		Set<String> declaredTeams = validTeamKeys(document.teams(), invalidLocations);
		Set<String> declaredJobRoles = validJobRoleKeys(document.jobRoles(), invalidLocations);
		for (int index = 0; index < people.size(); index++) {
			OrganisationDocumentV1.PositionEntry person = people.get(index);
			if (validReferenceName(person.jobRole())) {
				String key = OrganisationDocumentValidator.normalizedKey(person.jobRole());
				if (!declaredJobRoles.contains(key) && !existingJobRoles.containsKey(key)) {
					issues.add(new OrganisationImportIssue(OrganisationImportIssueCode.JOB_ROLE_NOT_FOUND,
							"/positions/" + index + "/jobRole"));
				}
			}
			if (validReferenceName(person.team())) {
				String key = OrganisationDocumentValidator.normalizedKey(person.team());
				if (!declaredTeams.contains(key) && !existingTeams.containsKey(key)) {
					issues.add(new OrganisationImportIssue(OrganisationImportIssueCode.TEAM_NOT_FOUND,
							"/positions/" + index + "/team"));
				}
			}
		}
	}

	private static Set<String> validTeamKeys(
			List<OrganisationDocumentV1.TeamEntry> teams,
			Set<String> invalidLocations) {
		return java.util.stream.IntStream.range(0, teams.size())
				.filter(index -> !invalidLocations.contains("/teams/" + index + "/name")
						&& !invalidLocations.contains("/teams/" + index + "/colour"))
				.mapToObj(teams::get).filter(team -> validReferenceName(team.name()) && validColour(team.colour()))
				.map(OrganisationDocumentV1.TeamEntry::name).map(OrganisationDocumentValidator::normalizedKey)
				.collect(Collectors.toSet());
	}

	private static Set<String> validJobRoleKeys(
			List<OrganisationDocumentV1.JobRoleEntry> jobRoles,
			Set<String> invalidLocations) {
		return java.util.stream.IntStream.range(0, jobRoles.size())
				.filter(index -> !invalidLocations.contains("/jobRoles/" + index + "/name"))
				.mapToObj(jobRoles::get).map(OrganisationDocumentV1.JobRoleEntry::name)
				.filter(OrganisationCatalogueMergePlanner::validReferenceName)
				.map(OrganisationDocumentValidator::normalizedKey).collect(Collectors.toSet());
	}

	private static boolean validReferenceName(String value) {
		return value != null && !value.strip().isEmpty()
				&& value.strip().length() <= OrganisationDocumentValidator.MAX_NAME_LENGTH;
	}

	private static boolean validColour(String value) {
		return value != null && value.matches("^#[0-9a-fA-F]{6}$");
	}

	private static Map<String, OrganisationDataSnapshot.TeamSnapshot> indexTeams(
			List<OrganisationDataSnapshot.TeamSnapshot> teams) {
		Map<String, OrganisationDataSnapshot.TeamSnapshot> indexed = new LinkedHashMap<>();
		for (OrganisationDataSnapshot.TeamSnapshot team : teams) {
			indexed.put(OrganisationDocumentValidator.normalizedKey(team.name()), team);
		}
		return indexed;
	}

	private static Map<String, OrganisationDataSnapshot.JobRoleSnapshot> indexJobRoles(
			List<OrganisationDataSnapshot.JobRoleSnapshot> jobRoles) {
		Map<String, OrganisationDataSnapshot.JobRoleSnapshot> indexed = new LinkedHashMap<>();
		for (OrganisationDataSnapshot.JobRoleSnapshot jobRole : jobRoles) {
			indexed.put(OrganisationDocumentValidator.normalizedKey(jobRole.name()), jobRole);
		}
		return indexed;
	}
}
