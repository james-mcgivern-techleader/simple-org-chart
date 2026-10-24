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
		String fullName,
		String email,
		String supplierName,
		UUID managerId,
		List<UserRole> roles,
		TeamSummary team,
		JobRoleSummary jobRole,
		long reportCount,
		List<OrgChartResponse> reports) {

	static OrgChartResponse from(OrgChartNode node) {
		User user = node.user();
		return new OrgChartResponse(
				user.getId(),
				user.getFullName(),
				user.getEmail().value(),
				user.getSupplierName(),
				user.getManagerId(),
				user.getRoles().stream().sorted(Comparator.comparing(UserRole::name)).toList(),
				TeamSummary.from(node.team()),
				JobRoleSummary.from(node.jobRole()),
				node.reportCount(),
				node.reports().stream().map(OrgChartResponse::from).toList());
	}

	public record TeamSummary(UUID id, String name, String colour) {

		static TeamSummary from(Team team) {
			return team == null ? null : new TeamSummary(team.getId(), team.getName(), team.getColour());
		}
	}

	public record JobRoleSummary(UUID id, String name) {

		static JobRoleSummary from(JobRole jobRole) {
			return jobRole == null ? null : new JobRoleSummary(jobRole.getId(), jobRole.getName());
		}
	}
}
