package com.jm.simpleorgchart.orgchart;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import com.jm.simpleorgchart.jobrole.JobRole;
import com.jm.simpleorgchart.team.Team;
import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.user.UserRole;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "OrgChartResponse")
public record OrgChartResponse(
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) UUID managerPositionId,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, allowableValues = {"VACANT", "OCCUPIED"}) String occupancy,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) Occupant occupant,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) TeamSummary team,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) JobRoleSummary jobRole,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, minimum = "0") long reportCount,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<OrgChartResponse> reports) {

	static OrgChartResponse from(OrgChartNode node) {
		return new OrgChartResponse(node.id(), node.managerPositionId(),
				node.occupant() == null ? "VACANT" : "OCCUPIED", Occupant.from(node.occupant()),
				TeamSummary.from(node.team()), JobRoleSummary.from(node.jobRole()), node.reportCount(),
				node.reports().stream().map(OrgChartResponse::from).toList());
	}

	@Schema(name = "OrgChartOccupant")
	public record Occupant(
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String fullName,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String email,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) String supplierName,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<UserRole> roles) {
		static Occupant from(User user) {
			return user == null ? null : new Occupant(user.getId(), user.getFullName(), user.getEmail().value(),
					user.getSupplierName(), user.getRoles().stream().sorted(Comparator.comparing(UserRole::name)).toList());
		}
	}

	@Schema(name = "OrgChartTeamSummary")
	public record TeamSummary(
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, pattern = "^#[0-9a-fA-F]{6}$") String colour) {
		static TeamSummary from(Team team) {
			return team == null ? null : new TeamSummary(team.getId(), team.getName(), team.getColour());
		}
	}

	@Schema(name = "OrgChartJobRoleSummary")
	public record JobRoleSummary(
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name) {
		static JobRoleSummary from(JobRole jobRole) {
			return new JobRoleSummary(jobRole.getId(), jobRole.getName());
		}
	}
}
