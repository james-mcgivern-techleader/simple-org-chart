package com.jm.simpleorgchart.orgchart;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.jm.simpleorgchart.jobrole.JobRole;
import com.jm.simpleorgchart.jobrole.JobRoleService;
import com.jm.simpleorgchart.team.Team;
import com.jm.simpleorgchart.team.TeamNotFoundException;
import com.jm.simpleorgchart.team.TeamService;
import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.user.UserNotFoundException;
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
		Map<UUID, List<User>> reportsByManagerId = reportsByManagerId(users);

		return users.stream()
				.filter(user -> user.getManagerId() == null)
				.map(user -> buildNode(user, teamsById, jobRolesById, reportsByManagerId))
				.toList();
	}

	public List<OrgChartNode> getDefaultOrgChart() {
		List<User> roots = userService.findUsersWithoutManager();
		Map<UUID, List<User>> reportsByManagerId = new LinkedHashMap<>();
		Set<UUID> visibleUserIds = new HashSet<>();
		for (User root : roots) {
			visibleUserIds.add(root.getId());
			List<User> reports = userService.findUsersByManagerId(root.getId());
			reportsByManagerId.put(root.getId(), reports);
			reports.forEach(report -> visibleUserIds.add(report.getId()));
		}
		Map<UUID, Long> reportCounts = userService.countReportsByManagerIds(visibleUserIds);
		Map<UUID, Team> teamsById = teamsById();
		Map<UUID, JobRole> jobRolesById = jobRolesById();

		return roots.stream()
				.map(root -> {
					List<OrgChartNode> reports = reportsByManagerId.getOrDefault(root.getId(), List.of()).stream()
							.map(report -> enrichNode(
									report,
									teamsById,
									jobRolesById,
									reportCounts.getOrDefault(report.getId(), 0L),
									List.of()))
							.toList();
					return enrichNode(
							root,
							teamsById,
							jobRolesById,
							reportCounts.getOrDefault(root.getId(), 0L),
							reports);
				})
				.toList();
	}

	public List<OrgChartNode> findUsersByManagerId(UUID managerId) {
		List<User> reports = userService.findUsersByManagerId(managerId);
		if (reports.isEmpty()) {
			return List.of();
		}
		Set<UUID> reportIds = reports.stream().map(User::getId).collect(Collectors.toSet());
		Map<UUID, Long> reportCounts = userService.countReportsByManagerIds(reportIds);
		Map<UUID, Team> teamsById = teamsById();
		Map<UUID, JobRole> jobRolesById = jobRolesById();
		return reports.stream()
				.map(report -> enrichNode(
						report,
						teamsById,
						jobRolesById,
						reportCounts.getOrDefault(report.getId(), 0L),
						List.of()))
				.toList();
	}

	public OrgChartNode getFocusedOrgChart(UUID userId) {
		List<User> users = userService.list();
		Map<UUID, User> usersById = usersById(users);
		Map<UUID, Team> teamsById = teamsById();
		Map<UUID, JobRole> jobRolesById = jobRolesById();
		Map<UUID, List<User>> reportsByManagerId = reportsByManagerId(users);
		User selectedUser = usersById.get(userId);
		if (selectedUser == null) {
			throw new UserNotFoundException(userId);
		}

		List<User> ancestors = ancestorsOf(selectedUser, usersById);
		OrgChartNode selectedSubtree = buildFocusedNode(
				selectedUser,
				teamsById,
				jobRolesById,
				reportsByManagerId,
				new HashSet<>());
		for (User ancestor : ancestors) {
			selectedSubtree = enrichNode(ancestor, teamsById, jobRolesById, List.of(selectedSubtree));
		}
		return selectedSubtree;
	}

	public List<OrgChartNode> getFocusedTeamOrgChart(UUID teamId) {
		List<User> users = userService.list();
		Map<UUID, User> usersById = usersById(users);
		Map<UUID, Team> teamsById = teamsById(teamService.list());
		Map<UUID, JobRole> jobRolesById = jobRolesById(jobRoleService.list());
		if (!teamsById.containsKey(teamId)) {
			throw new TeamNotFoundException(teamId);
		}
		validateReportingGraph(users, usersById);

		List<User> members = users.stream()
				.filter(user -> teamId.equals(user.getTeamId()))
				.toList();
		Set<UUID> memberIds = members.stream().map(User::getId).collect(Collectors.toSet());
		Map<UUID, List<User>> reportsByManagerId = reportsByManagerId(members);

		return members.stream()
				.filter(user -> user.getManagerId() == null || !memberIds.contains(user.getManagerId()))
				.map(user -> buildNode(user, teamsById, jobRolesById, reportsByManagerId))
				.toList();
	}

	private OrgChartNode buildNode(
			User user,
			Map<UUID, Team> teamsById,
			Map<UUID, JobRole> jobRolesById,
			Map<UUID, List<User>> reportsByManagerId) {
		List<OrgChartNode> reports = reportsByManagerId.getOrDefault(user.getId(), List.of()).stream()
				.map(report -> buildNode(report, teamsById, jobRolesById, reportsByManagerId))
				.toList();
		return enrichNode(user, teamsById, jobRolesById, reports);
	}

	private OrgChartNode buildFocusedNode(
			User user,
			Map<UUID, Team> teamsById,
			Map<UUID, JobRole> jobRolesById,
			Map<UUID, List<User>> reportsByManagerId,
			Set<UUID> visitedUserIds) {
		if (!visitedUserIds.add(user.getId())) {
			throw new InvalidOrgChartException("Reporting cycle detected at user: " + user.getId());
		}
		List<OrgChartNode> reports = reportsByManagerId.getOrDefault(user.getId(), List.of()).stream()
				.map(report -> buildFocusedNode(report, teamsById, jobRolesById, reportsByManagerId, visitedUserIds))
				.toList();
		return enrichNode(user, teamsById, jobRolesById, reports);
	}

	private List<User> ancestorsOf(User selectedUser, Map<UUID, User> usersById) {
		List<User> ancestors = new ArrayList<>();
		Set<UUID> visitedUserIds = new HashSet<>();
		User current = selectedUser;
		while (true) {
			if (!visitedUserIds.add(current.getId())) {
				throw new InvalidOrgChartException("Manager cycle detected at user: " + current.getId());
			}
			UUID managerId = current.getManagerId();
			if (managerId == null) {
				return ancestors;
			}
			User manager = usersById.get(managerId);
			if (manager == null) {
				throw new InvalidOrgChartException("Missing manager: " + managerId);
			}
			ancestors.add(manager);
			current = manager;
		}
	}

	private Map<UUID, Team> teamsById() {
		return teamsById(teamService.list());
	}

	private Map<UUID, Team> teamsById(List<Team> teams) {
		Map<UUID, Team> teamsById = new LinkedHashMap<>();
		for (Team team : teams) {
			if (teamsById.putIfAbsent(team.getId(), team) != null) {
				throw new InvalidOrgChartException("Duplicate team ID: " + team.getId());
			}
		}
		return teamsById;
	}

	private Map<UUID, User> usersById(List<User> users) {
		Map<UUID, User> usersById = new LinkedHashMap<>();
		for (User user : users) {
			if (usersById.putIfAbsent(user.getId(), user) != null) {
				throw new InvalidOrgChartException("Duplicate user ID: " + user.getId());
			}
		}
		return usersById;
	}

	private Map<UUID, JobRole> jobRolesById() {
		return jobRolesById(jobRoleService.list());
	}

	private Map<UUID, JobRole> jobRolesById(List<JobRole> jobRoles) {
		Map<UUID, JobRole> jobRolesById = new LinkedHashMap<>();
		for (JobRole jobRole : jobRoles) {
			if (jobRolesById.putIfAbsent(jobRole.getId(), jobRole) != null) {
				throw new InvalidOrgChartException("Duplicate job role ID: " + jobRole.getId());
			}
		}
		return jobRolesById;
	}

	private void validateReportingGraph(List<User> users, Map<UUID, User> usersById) {
		Map<UUID, VisitState> visitStates = new LinkedHashMap<>();
		for (User start : users) {
			if (visitStates.get(start.getId()) == VisitState.VALIDATED) {
				continue;
			}
			List<UUID> path = new ArrayList<>();
			User current = start;
			while (current != null) {
				VisitState currentState = visitStates.get(current.getId());
				if (currentState == VisitState.VALIDATED) {
					break;
				}
				if (currentState == VisitState.VISITING) {
					throw new InvalidOrgChartException("Reporting cycle detected at user: " + current.getId());
				}
				visitStates.put(current.getId(), VisitState.VISITING);
				path.add(current.getId());
				UUID managerId = current.getManagerId();
				if (managerId == null) {
					break;
				}
				current = usersById.get(managerId);
				if (current == null) {
					throw new InvalidOrgChartException("Missing manager: " + managerId);
				}
			}
			path.forEach(userId -> visitStates.put(userId, VisitState.VALIDATED));
		}
	}

	private Map<UUID, List<User>> reportsByManagerId(List<User> users) {
		return users.stream()
				.filter(user -> user.getManagerId() != null)
				.collect(Collectors.groupingBy(
						User::getManagerId,
						LinkedHashMap::new,
						Collectors.toList()));
	}

	private OrgChartNode enrichNode(
			User user,
			Map<UUID, Team> teamsById,
			Map<UUID, JobRole> jobRolesById,
			List<OrgChartNode> reports) {
		Team team = user.getTeamId() == null ? null : teamsById.get(user.getTeamId());
		JobRole jobRole = user.getJobRole() == null ? null : jobRolesById.get(user.getJobRole().getId());
		return new OrgChartNode(user, team, jobRole, reports);
	}

	private OrgChartNode enrichNode(
			User user,
			Map<UUID, Team> teamsById,
			Map<UUID, JobRole> jobRolesById,
			long reportCount,
			List<OrgChartNode> reports) {
		Team team = user.getTeamId() == null ? null : teamsById.get(user.getTeamId());
		JobRole jobRole = user.getJobRole() == null ? null : jobRolesById.get(user.getJobRole().getId());
		return new OrgChartNode(user, team, jobRole, reportCount, reports);
	}

	private enum VisitState {
		VISITING,
		VALIDATED
	}
}
