package com.jm.simpleorgchart.orgchart;

import java.util.List;
import java.util.UUID;

import com.jm.simpleorgchart.jobrole.JobRole;
import com.jm.simpleorgchart.team.Team;
import com.jm.simpleorgchart.user.User;

public record OrgChartNode(UUID id, UUID managerPositionId, User occupant, Team team, JobRole jobRole,
		long reportCount, List<OrgChartNode> reports) {

	public OrgChartNode {
		reports = List.copyOf(reports);
		if (reportCount < reports.size()) {
			throw new IllegalArgumentException("Report count cannot be smaller than loaded reports");
		}
	}

	// Temporary source adapters for the image renderer, migrated in Task 6.
	@Deprecated
	public User user() { return occupant; }

	@Deprecated
	public OrgChartNode(User user, Team team, JobRole jobRole, long reportCount, List<OrgChartNode> reports) {
		this(user.getId(), null, user, team, jobRole, reportCount, reports);
	}

	@Deprecated
	public OrgChartNode(User user, Team team, JobRole jobRole, List<OrgChartNode> reports) {
		this(user, team, jobRole, reports.size(), reports);
	}
}
