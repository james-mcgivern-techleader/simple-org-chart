package com.jm.simpleorgchart.orgchart;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import com.jm.simpleorgchart.jobrole.JobRole;
import com.jm.simpleorgchart.team.Team;
import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.user.UserRole;

public record OrgChartResponse(
		UUID id,
		UUID managerPositionId,
		String occupancy,
		Occupant occupant,
		TeamSummary team,
		JobRoleSummary jobRole,
		long reportCount,
		List<OrgChartResponse> reports) {

	static OrgChartResponse from(OrgChartNode node) {
		return new OrgChartResponse(node.id(), node.managerPositionId(),
				node.occupant() == null ? "VACANT" : "OCCUPIED", Occupant.from(node.occupant()),
				TeamSummary.from(node.team()), JobRoleSummary.from(node.jobRole()), node.reportCount(),
				node.reports().stream().map(OrgChartResponse::from).toList());
	}

	public record Occupant(UUID id, String fullName, String email, String supplierName, List<UserRole> roles) {
		static Occupant from(User user) {
			return user == null ? null : new Occupant(user.getId(), user.getFullName(), user.getEmail().value(),
					user.getSupplierName(), user.getRoles().stream().sorted(Comparator.comparing(UserRole::name)).toList());
		}
	}

	public record TeamSummary(UUID id, String name, String colour) {
		static TeamSummary from(Team team) {
			return team == null ? null : new TeamSummary(team.getId(), team.getName(), team.getColour());
		}
	}

	public record JobRoleSummary(UUID id, String name) {
		static JobRoleSummary from(JobRole jobRole) {
			return new JobRoleSummary(jobRole.getId(), jobRole.getName());
		}
	}
}
