package com.jm.simpleorgchart.health;

import java.util.List;
import java.util.UUID;

public record OrganisationHealthSnapshot(Overview overview, Attention attention) {

	public record Overview(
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
			List<Person> rootCandidates,
			List<Person> peopleWithoutTeams,
			List<Person> incompleteProfiles,
			List<TeamIndicator> onePersonTeams,
			List<SimilarJobRoles> similarJobRoles,
			List<WideManagerSpan> wideManagerSpans) {

		public Attention {
			rootCandidates = List.copyOf(rootCandidates);
			peopleWithoutTeams = List.copyOf(peopleWithoutTeams);
			incompleteProfiles = List.copyOf(incompleteProfiles);
			onePersonTeams = List.copyOf(onePersonTeams);
			similarJobRoles = List.copyOf(similarJobRoles);
			wideManagerSpans = List.copyOf(wideManagerSpans);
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

	public record WideManagerSpan(UUID userId, String fullName, long directReportCount) {
	}
}
