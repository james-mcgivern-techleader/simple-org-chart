package com.jm.simpleorgchart.health;

import java.util.List;
import java.util.UUID;

public record OrganisationHealthSnapshot(Overview overview, Attention attention) {

	public record Overview(
			long totalPositions,
			long occupiedPositions,
			long vacantPositions,
			double vacancyRate,
			long totalPeople,
			long contractorCount,
			long totalTeams,
			List<TeamSize> teamSizes,
			Structure structure) {

		public Overview {
			teamSizes = List.copyOf(teamSizes);
		}
	}

	public record TeamSize(UUID teamId, String teamName, String colour, long memberCount) {
	}

	public record Structure(
			long managerCount,
			double averageManagerSpan,
			long maximumManagerSpan,
			double averageReportingDepth,
			int maximumReportingDepth) {
	}

	public record Attention(
			int additionalRootCount,
			List<PositionIndicator> rootCandidates,
			List<PositionIndicator> positionsWithoutTeams,
			List<Person> incompleteProfiles,
			List<TeamIndicator> onePersonTeams,
			List<SimilarJobRoles> similarJobRoles,
			List<ManagerSpan> wideManagerSpans,
			List<ManagerSpan> vacantManagers) {

		public Attention {
			rootCandidates = List.copyOf(rootCandidates);
			positionsWithoutTeams = List.copyOf(positionsWithoutTeams);
			incompleteProfiles = List.copyOf(incompleteProfiles);
			onePersonTeams = List.copyOf(onePersonTeams);
			similarJobRoles = List.copyOf(similarJobRoles);
			wideManagerSpans = List.copyOf(wideManagerSpans);
			vacantManagers = List.copyOf(vacantManagers);
		}
	}

	public record Person(UUID userId, String fullName) {
	}

	public record TeamIndicator(UUID teamId, String teamName) {
	}

	public record SimilarJobRoles(
			UUID firstRoleId,
			String firstRoleName,
			UUID secondRoleId,
			String secondRoleName) {
	}

	public record PositionIndicator(UUID positionId, String jobRoleName, String occupantFullName, boolean vacant) {
	}

	public record ManagerSpan(UUID positionId, String jobRoleName, String occupantFullName, boolean vacant, long directReportCount) {
	}
}
