package com.jm.simpleorgchart.health;

import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record OrganisationHealthResponse(Overview overview, Attention attention) {

	public static OrganisationHealthResponse from(OrganisationHealthSnapshot snapshot) {
		return new OrganisationHealthResponse(
				Overview.from(snapshot.overview()),
				snapshot.attention() == null ? null : Attention.from(snapshot.attention()));
	}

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

		private static Overview from(OrganisationHealthSnapshot.Overview overview) {
			return new Overview(
					overview.totalPositions(),
					overview.occupiedPositions(),
					overview.vacantPositions(),
					overview.vacancyRate(),
					overview.totalPeople(),
					overview.contractorCount(),
					overview.totalTeams(),
					overview.teamSizes().stream().map(TeamSize::from).toList(),
					Structure.from(overview.structure()));
		}
	}

	public record TeamSize(UUID teamId, String teamName, String colour, long memberCount) {

		private static TeamSize from(OrganisationHealthSnapshot.TeamSize team) {
			return new TeamSize(team.teamId(), team.teamName(), team.colour(), team.memberCount());
		}
	}

	public record Structure(
			long managerCount,
			double averageManagerSpan,
			long maximumManagerSpan,
			double averageReportingDepth,
			int maximumReportingDepth) {

		private static Structure from(OrganisationHealthSnapshot.Structure structure) {
			return new Structure(
					structure.managerCount(),
					structure.averageManagerSpan(),
					structure.maximumManagerSpan(),
					structure.averageReportingDepth(),
					structure.maximumReportingDepth());
		}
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

		private static Attention from(OrganisationHealthSnapshot.Attention attention) {
			return new Attention(
					attention.additionalRootCount(),
					attention.rootCandidates().stream().map(PositionIndicator::from).toList(),
					attention.positionsWithoutTeams().stream().map(PositionIndicator::from).toList(),
					attention.incompleteProfiles().stream().map(Person::from).toList(),
					attention.onePersonTeams().stream().map(TeamIndicator::from).toList(),
					attention.similarJobRoles().stream().map(SimilarJobRoles::from).toList(),
					attention.wideManagerSpans().stream().map(ManagerSpan::from).toList(),
					attention.vacantManagers().stream().map(ManagerSpan::from).toList());
		}
	}

	public record Person(UUID userId, String fullName) {

		private static Person from(OrganisationHealthSnapshot.Person person) {
			return new Person(person.userId(), person.fullName());
		}
	}

	public record TeamIndicator(UUID teamId, String teamName) {

		private static TeamIndicator from(OrganisationHealthSnapshot.TeamIndicator team) {
			return new TeamIndicator(team.teamId(), team.teamName());
		}
	}

	public record SimilarJobRoles(
			UUID firstRoleId,
			String firstRoleName,
			UUID secondRoleId,
			String secondRoleName) {

		private static SimilarJobRoles from(OrganisationHealthSnapshot.SimilarJobRoles roles) {
			return new SimilarJobRoles(
					roles.firstRoleId(),
					roles.firstRoleName(),
					roles.secondRoleId(),
					roles.secondRoleName());
		}
	}

	public record PositionIndicator(UUID positionId, String jobRoleName, String occupantFullName, boolean vacant) {

		private static PositionIndicator from(OrganisationHealthSnapshot.PositionIndicator position) {
			return new PositionIndicator(position.positionId(), position.jobRoleName(),
					position.occupantFullName(), position.vacant());
		}
	}

	public record ManagerSpan(
			UUID positionId,
			String jobRoleName,
			String occupantFullName,
			boolean vacant,
			long directReportCount) {

		private static ManagerSpan from(OrganisationHealthSnapshot.ManagerSpan span) {
			return new ManagerSpan(span.positionId(), span.jobRoleName(), span.occupantFullName(),
					span.vacant(), span.directReportCount());
		}
	}
}
