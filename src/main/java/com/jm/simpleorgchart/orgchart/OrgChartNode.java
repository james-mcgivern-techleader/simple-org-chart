package com.jm.simpleorgchart.orgchart;

import java.util.List;

import com.jm.simpleorgchart.jobrole.JobRole;
import com.jm.simpleorgchart.team.Team;
import com.jm.simpleorgchart.user.User;

public record OrgChartNode(User user, Team team, JobRole jobRole, List<OrgChartNode> reports) {

	public OrgChartNode {
		reports = List.copyOf(reports);
	}
}
