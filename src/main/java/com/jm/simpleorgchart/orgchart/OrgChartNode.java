package com.jm.simpleorgchart.orgchart;

import java.util.List;
import java.util.UUID;

import com.jm.simpleorgchart.jobrole.JobRole;
import com.jm.simpleorgchart.team.Team;
import com.jm.simpleorgchart.user.User;

public record OrgChartNode(UUID id, UUID managerPositionId, User occupant, Team team, JobRole jobRole,
		long reportCount, List<OrgChartNode> reports, String visibleEmail, String visibleSupplierName) {

	public OrgChartNode {
		reports = List.copyOf(reports);
		if (reportCount < reports.size()) {
			throw new IllegalArgumentException("Report count cannot be smaller than loaded reports");
		}
	}

}
