package com.jm.simpleorgchart.health;

import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonInclude;

import io.swagger.v3.oas.annotations.media.Schema;

@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(name = "OrganisationHealthResponse")
public record OrganisationHealthResponse(
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) Overview overview,
		@Schema(requiredMode = Schema.RequiredMode.NOT_REQUIRED) Attention attention) {

	public static OrganisationHealthResponse from(OrganisationHealthSnapshot snapshot) {
		return new OrganisationHealthResponse(
				Overview.from(snapshot.overview()),
				snapshot.attention() == null ? null : Attention.from(snapshot.attention()));
	}

	@Schema(name = "OrganisationHealthOverview")
	public record Overview(
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") long totalPositions,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") long occupiedPositions,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") long vacantPositions,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") double vacancyRate,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") long totalPeople,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") long contractorCount,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") long totalTeams,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<TeamSize> teamSizes,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) Structure structure) {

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

	@Schema(name = "OrganisationHealthTeamSize")
	public record TeamSize(
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID teamId,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String teamName,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, pattern = "^#[0-9a-fA-F]{6}$") String colour,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") long memberCount) {

		private static TeamSize from(OrganisationHealthSnapshot.TeamSize team) {
			return new TeamSize(team.teamId(), team.teamName(), team.colour(), team.memberCount());
		}
	}

	@Schema(name = "OrganisationHealthStructure")
	public record Structure(
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") long managerCount,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") double averageManagerSpan,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") long maximumManagerSpan,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") double averageReportingDepth,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") int maximumReportingDepth) {

		private static Structure from(OrganisationHealthSnapshot.Structure structure) {
			return new Structure(
					structure.managerCount(),
					structure.averageManagerSpan(),
					structure.maximumManagerSpan(),
					structure.averageReportingDepth(),
					structure.maximumReportingDepth());
		}
	}

	@Schema(name = "OrganisationHealthAttention")
	public record Attention(
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") int additionalRootCount,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<PositionIndicator> rootCandidates,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<PositionIndicator> positionsWithoutTeams,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Person> incompleteProfiles,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<TeamIndicator> onePersonTeams,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<SimilarJobRoles> similarJobRoles,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<ManagerSpan> wideManagerSpans,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<ManagerSpan> vacantManagers) {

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

	@Schema(name = "OrganisationHealthPerson")
	public record Person(
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID userId,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String fullName) {

		private static Person from(OrganisationHealthSnapshot.Person person) {
			return new Person(person.userId(), person.fullName());
		}
	}

	@Schema(name = "OrganisationHealthTeamIndicator")
	public record TeamIndicator(
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID teamId,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String teamName) {

		private static TeamIndicator from(OrganisationHealthSnapshot.TeamIndicator team) {
			return new TeamIndicator(team.teamId(), team.teamName());
		}
	}

	@Schema(name = "OrganisationHealthSimilarJobRoles")
	public record SimilarJobRoles(
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID firstRoleId,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String firstRoleName,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID secondRoleId,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String secondRoleName) {

		private static SimilarJobRoles from(OrganisationHealthSnapshot.SimilarJobRoles roles) {
			return new SimilarJobRoles(
					roles.firstRoleId(),
					roles.firstRoleName(),
					roles.secondRoleId(),
					roles.secondRoleName());
		}
	}

	@Schema(name = "OrganisationHealthPositionIndicator")
	public record PositionIndicator(
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID positionId,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String jobRoleName,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) String occupantFullName,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean vacant) {

		private static PositionIndicator from(OrganisationHealthSnapshot.PositionIndicator position) {
			return new PositionIndicator(position.positionId(), position.jobRoleName(),
					position.occupantFullName(), position.vacant());
		}
	}

	@Schema(name = "OrganisationHealthManagerSpan")
	public record ManagerSpan(
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID positionId,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String jobRoleName,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) String occupantFullName,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean vacant,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") long directReportCount) {

		private static ManagerSpan from(OrganisationHealthSnapshot.ManagerSpan span) {
			return new ManagerSpan(span.positionId(), span.jobRoleName(), span.occupantFullName(),
					span.vacant(), span.directReportCount());
		}
	}
}
