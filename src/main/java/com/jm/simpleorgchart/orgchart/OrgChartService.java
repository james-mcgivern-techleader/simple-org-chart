package com.jm.simpleorgchart.orgchart;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.jm.simpleorgchart.jobrole.JobRole;
import com.jm.simpleorgchart.jobrole.JobRoleService;
import com.jm.simpleorgchart.team.Team;
import com.jm.simpleorgchart.team.TeamService;
import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.user.UserService;

@Service
@Transactional(readOnly = true)
public class OrgChartService {

	private final UserService userService;
	private final TeamService teamService;
	private final JobRoleService jobRoleService;

	public OrgChartService(UserService userService, TeamService teamService, JobRoleService jobRoleService) {
		this.userService = userService;
		this.teamService = teamService;
		this.jobRoleService = jobRoleService;
	}

	public List<OrgChartNode> getOrgChart() {
		List<User> users = userService.list();
		Map<UUID, Team> teamsById = teamService.list().stream()
				.collect(Collectors.toMap(Team::getId, Function.identity()));
		Map<UUID, JobRole> jobRolesById = jobRoleService.list().stream()
				.collect(Collectors.toMap(JobRole::getId, Function.identity()));
		Map<UUID, List<User>> reportsByManagerId = users.stream()
				.filter(user -> user.getManagerId() != null)
				.collect(Collectors.groupingBy(
						User::getManagerId,
						LinkedHashMap::new,
						Collectors.toList()));

		return users.stream()
				.filter(user -> user.getManagerId() == null)
				.map(user -> buildNode(user, teamsById, jobRolesById, reportsByManagerId))
				.toList();
	}

	private OrgChartNode buildNode(
			User user,
			Map<UUID, Team> teamsById,
			Map<UUID, JobRole> jobRolesById,
			Map<UUID, List<User>> reportsByManagerId) {
		Team team = user.getTeamId() == null ? null : teamsById.get(user.getTeamId());
		JobRole jobRole = user.getJobRole() == null ? null : jobRolesById.get(user.getJobRole().getId());
		List<OrgChartNode> reports = reportsByManagerId.getOrDefault(user.getId(), List.of()).stream()
				.map(report -> buildNode(report, teamsById, jobRolesById, reportsByManagerId))
				.toList();
		return new OrgChartNode(user, team, jobRole, reports);
	}
}
