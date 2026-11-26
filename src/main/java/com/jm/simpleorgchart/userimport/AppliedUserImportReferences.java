package com.jm.simpleorgchart.userimport;

import java.util.Map;
import java.util.UUID;

public record AppliedUserImportReferences(
		Map<UserImportReference, UUID> users,
		Map<PositionImportReference, UUID> positions,
		Map<TeamImportReference, UUID> teams,
		Map<JobRoleImportReference, UUID> jobRoles) {

	public AppliedUserImportReferences {
		users = defensiveCopy(users);
		positions = defensiveCopy(positions);
		teams = defensiveCopy(teams);
		jobRoles = defensiveCopy(jobRoles);
	}

	public UUID requirePositionId(PositionImportReference reference) {
		if (reference instanceof PositionImportReference.Existing existing && existing.id() != null) {
			return existing.id();
		}
		if (reference instanceof PositionImportReference.Proposed proposed && proposed.occupantEmail() != null) {
			UUID id = positions.get(reference);
			if (id != null) {
				return id;
			}
		}
		throw invalid();
	}

	public UUID requireUserId(UserImportReference reference) {
		if (reference instanceof UserImportReference.Existing existing) {
			if (existing.id() == null) {
				throw invalid();
			}
			return existing.id();
		}
		if (!(reference instanceof UserImportReference.Proposed proposed) || proposed.email() == null) {
			throw invalid();
		}
		UUID resolved = users.get(reference);
		if (resolved != null) {
			return resolved;
		}
		throw invalid();
	}

	public UUID requireTeamId(TeamImportReference reference) {
		if (reference instanceof TeamImportReference.Existing existing) {
			if (existing.id() == null) {
				throw invalid();
			}
			return existing.id();
		}
		if (!(reference instanceof TeamImportReference.Proposed proposed) || proposed.normalizedKey() == null) {
			throw invalid();
		}
		UUID resolved = teams.get(reference);
		if (resolved != null) {
			return resolved;
		}
		throw invalid();
	}

	public UUID requireJobRoleId(JobRoleImportReference reference) {
		if (reference instanceof JobRoleImportReference.Existing existing) {
			if (existing.id() == null) {
				throw invalid();
			}
			return existing.id();
		}
		if (!(reference instanceof JobRoleImportReference.Proposed proposed) || proposed.normalizedKey() == null) {
			throw invalid();
		}
		UUID resolved = jobRoles.get(reference);
		if (resolved != null) {
			return resolved;
		}
		throw invalid();
	}

	private static <K> Map<K, UUID> defensiveCopy(Map<K, UUID> references) {
		if (references == null || references.entrySet().stream()
				.anyMatch(entry -> entry.getKey() == null || entry.getValue() == null)) {
			throw invalid();
		}
		return Map.copyOf(references);
	}

	private static InvalidUserImportProposalException invalid() {
		return new InvalidUserImportProposalException();
	}
}
