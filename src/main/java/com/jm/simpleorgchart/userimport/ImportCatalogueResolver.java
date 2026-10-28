package com.jm.simpleorgchart.userimport;

import static java.util.Comparator.comparingLong;
import static java.util.Locale.ROOT;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class ImportCatalogueResolver {

	private static final String DEFAULT_TEAM_COLOUR = "#ffffff";

	ResolvedImportCatalogues resolve(List<ImportCandidate> candidates, UserImportSnapshot snapshot) {
		Map<String, TeamImportReference.Existing> existingTeams = indexTeams(snapshot.teams());
		Map<String, JobRoleImportReference.Existing> existingJobRoles = indexJobRoles(snapshot.jobRoles());
		Map<String, ProposedTeam> proposedTeams = new LinkedHashMap<>();
		Map<String, ProposedJobRole> proposedJobRoles = new LinkedHashMap<>();

		candidates.stream()
				.sorted(comparingLong(ImportCandidate::recordNumber))
				.forEach(candidate -> collectProposals(
						candidate, existingTeams, existingJobRoles, proposedTeams, proposedJobRoles));

		List<ResolvedImportCandidate> resolvedCandidates = candidates.stream()
				.map(candidate -> resolveCandidate(
						candidate, existingTeams, existingJobRoles, proposedTeams, proposedJobRoles))
				.toList();
		return new ResolvedImportCatalogues(
				resolvedCandidates, List.copyOf(proposedTeams.values()), List.copyOf(proposedJobRoles.values()));
	}

	private static Map<String, TeamImportReference.Existing> indexTeams(List<ImportTeamSnapshot> teams) {
		Map<String, TeamImportReference.Existing> indexed = new LinkedHashMap<>();
		for (ImportTeamSnapshot team : teams) {
			indexed.put(normalizedKey(team.name()), new TeamImportReference.Existing(team.id()));
		}
		return indexed;
	}

	private static Map<String, JobRoleImportReference.Existing> indexJobRoles(
			List<ImportJobRoleSnapshot> jobRoles) {
		Map<String, JobRoleImportReference.Existing> indexed = new LinkedHashMap<>();
		for (ImportJobRoleSnapshot jobRole : jobRoles) {
			indexed.put(normalizedKey(jobRole.name()), new JobRoleImportReference.Existing(jobRole.id()));
		}
		return indexed;
	}

	private static void collectProposals(
			ImportCandidate candidate,
			Map<String, TeamImportReference.Existing> existingTeams,
			Map<String, JobRoleImportReference.Existing> existingJobRoles,
			Map<String, ProposedTeam> proposedTeams,
			Map<String, ProposedJobRole> proposedJobRoles) {
		if (candidate.teamName() != null) {
			String teamKey = normalizedKey(candidate.teamName());
			if (!existingTeams.containsKey(teamKey)) {
				proposedTeams.computeIfAbsent(teamKey, key -> new ProposedTeam(
						new TeamImportReference.Proposed(key), candidate.teamName().strip(), DEFAULT_TEAM_COLOUR,
						candidate.recordNumber()));
			}
		}

		String jobRoleKey = normalizedKey(candidate.jobRoleName());
		if (!existingJobRoles.containsKey(jobRoleKey)) {
			proposedJobRoles.computeIfAbsent(jobRoleKey, key -> new ProposedJobRole(
					new JobRoleImportReference.Proposed(key), candidate.jobRoleName().strip(), candidate.recordNumber()));
		}
	}

	private static ResolvedImportCandidate resolveCandidate(
			ImportCandidate candidate,
			Map<String, TeamImportReference.Existing> existingTeams,
			Map<String, JobRoleImportReference.Existing> existingJobRoles,
			Map<String, ProposedTeam> proposedTeams,
			Map<String, ProposedJobRole> proposedJobRoles) {
		TeamImportReference team = resolveTeam(candidate.teamName(), existingTeams, proposedTeams);
		JobRoleImportReference jobRole = resolveJobRole(candidate.jobRoleName(), existingJobRoles, proposedJobRoles);
		return new ResolvedImportCandidate(
				candidate.recordNumber(), candidate.existingUserId(), candidate.fullName(), candidate.email(),
				candidate.managerEmail(), team, jobRole, candidate.supplierName(), candidate.roles());
	}

	private static TeamImportReference resolveTeam(
			String teamName,
			Map<String, TeamImportReference.Existing> existingTeams,
			Map<String, ProposedTeam> proposedTeams) {
		if (teamName == null) {
			return null;
		}
		String key = normalizedKey(teamName);
		TeamImportReference.Existing existing = existingTeams.get(key);
		return existing != null ? existing : proposedTeams.get(key).reference();
	}

	private static JobRoleImportReference resolveJobRole(
			String jobRoleName,
			Map<String, JobRoleImportReference.Existing> existingJobRoles,
			Map<String, ProposedJobRole> proposedJobRoles) {
		String key = normalizedKey(jobRoleName);
		JobRoleImportReference.Existing existing = existingJobRoles.get(key);
		return existing != null ? existing : proposedJobRoles.get(key).reference();
	}

	private static String normalizedKey(String value) {
		return value.strip().toLowerCase(ROOT);
	}
}
