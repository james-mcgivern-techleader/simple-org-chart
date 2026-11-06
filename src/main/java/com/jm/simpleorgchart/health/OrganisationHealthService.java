package com.jm.simpleorgchart.health;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.jm.simpleorgchart.jobrole.JobRoleService;
import com.jm.simpleorgchart.orgchart.InvalidOrgChartException;
import com.jm.simpleorgchart.team.Team;
import com.jm.simpleorgchart.team.TeamService;
import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.user.UserService;

@Service
@Transactional(readOnly = true)
public class OrganisationHealthService {

	static final int WIDE_MANAGER_SPAN_THRESHOLD = 10;

	private static final Comparator<OrganisationHealthSnapshot.TeamSize> TEAM_SIZE_ORDER = Comparator
			.comparingLong(OrganisationHealthSnapshot.TeamSize::memberCount).reversed()
			.thenComparing(OrganisationHealthSnapshot.TeamSize::teamName, String.CASE_INSENSITIVE_ORDER)
			.thenComparing(OrganisationHealthSnapshot.TeamSize::teamId);
	private static final Comparator<OrganisationHealthSnapshot.Person> PERSON_ORDER = Comparator
			.comparing(OrganisationHealthSnapshot.Person::fullName, String.CASE_INSENSITIVE_ORDER)
			.thenComparing(OrganisationHealthSnapshot.Person::userId);
	private static final Comparator<OrganisationHealthSnapshot.TeamIndicator> TEAM_ORDER = Comparator
			.comparing(OrganisationHealthSnapshot.TeamIndicator::teamName, String.CASE_INSENSITIVE_ORDER)
			.thenComparing(OrganisationHealthSnapshot.TeamIndicator::teamId);
	private static final Comparator<OrganisationHealthSnapshot.WideManagerSpan> WIDE_SPAN_ORDER = Comparator
			.comparingLong(OrganisationHealthSnapshot.WideManagerSpan::directReportCount).reversed()
			.thenComparing(OrganisationHealthSnapshot.WideManagerSpan::fullName, String.CASE_INSENSITIVE_ORDER)
			.thenComparing(OrganisationHealthSnapshot.WideManagerSpan::userId);

	private final UserService userService;
	private final TeamService teamService;
	private final JobRoleService jobRoleService;

	public OrganisationHealthService(
			UserService userService,
			TeamService teamService,
			JobRoleService jobRoleService) {
		this.userService = userService;
		this.teamService = teamService;
		this.jobRoleService = jobRoleService;
	}

	public OrganisationHealthSnapshot calculate(boolean includeAttention) {
		List<User> users = userService.list();
		List<Team> teams = teamService.list();
		Map<UUID, User> usersById = usersById(users);
		validateReportingGraph(users, usersById);
		Map<UUID, List<User>> reportsByManagerId = reportsByManagerId(users);
		Map<UUID, Integer> depths = reportingDepths(users, usersById);

		OrganisationHealthSnapshot.Overview overview = new OrganisationHealthSnapshot.Overview(
				users.size(),
				users.stream().filter(User::isContractor).count(),
				teams.size(),
				teamSizes(users, teams),
				structure(users, reportsByManagerId, depths));
		return new OrganisationHealthSnapshot(
				overview,
				includeAttention ? attention(users, teams, reportsByManagerId, usersById) : null);
	}

	private OrganisationHealthSnapshot.Attention attention(
			List<User> users,
			List<Team> teams,
			Map<UUID, List<User>> reportsByManagerId,
			Map<UUID, User> usersById) {
		List<OrganisationHealthSnapshot.Person> roots = users.stream()
				.filter(user -> user.getManagerId() == null)
				.map(OrganisationHealthService::person)
				.sorted(PERSON_ORDER)
				.toList();
		List<OrganisationHealthSnapshot.Person> rootCandidates = roots.size() > 1 ? roots : List.of();
		List<OrganisationHealthSnapshot.Person> peopleWithoutTeams = users.stream()
				.filter(user -> user.getTeamId() == null)
				.map(OrganisationHealthService::person)
				.sorted(PERSON_ORDER)
				.toList();
		List<OrganisationHealthSnapshot.Person> incompleteProfiles = users.stream()
				.filter(user -> user.getJobRole() == null)
				.map(OrganisationHealthService::person)
				.sorted(PERSON_ORDER)
				.toList();

		Map<UUID, Long> memberCounts = users.stream()
				.filter(user -> user.getTeamId() != null)
				.collect(Collectors.groupingBy(User::getTeamId, Collectors.counting()));
		List<OrganisationHealthSnapshot.TeamIndicator> onePersonTeams = teams.stream()
				.filter(team -> memberCounts.getOrDefault(team.getId(), 0L) == 1)
				.map(team -> new OrganisationHealthSnapshot.TeamIndicator(team.getId(), team.getName()))
				.sorted(TEAM_ORDER)
				.toList();

		List<OrganisationHealthSnapshot.SimilarJobRoles> similarJobRoles = JobRoleSimilarity
				.findMatches(jobRoleService.list()).stream()
				.map(match -> new OrganisationHealthSnapshot.SimilarJobRoles(
						match.first().getId(),
						match.first().getName(),
						match.second().getId(),
						match.second().getName()))
				.toList();

		List<OrganisationHealthSnapshot.WideManagerSpan> wideManagerSpans = reportsByManagerId.entrySet().stream()
				.filter(entry -> entry.getValue().size() > WIDE_MANAGER_SPAN_THRESHOLD)
				.map(entry -> {
					User manager = usersById.get(entry.getKey());
					return new OrganisationHealthSnapshot.WideManagerSpan(
							manager.getId(), manager.getFullName(), entry.getValue().size());
				})
				.sorted(WIDE_SPAN_ORDER)
				.toList();

		return new OrganisationHealthSnapshot.Attention(
				Math.max(0, roots.size() - 1),
				rootCandidates,
				peopleWithoutTeams,
				incompleteProfiles,
				onePersonTeams,
				similarJobRoles,
				wideManagerSpans);
	}

	private static OrganisationHealthSnapshot.Person person(User user) {
		return new OrganisationHealthSnapshot.Person(user.getId(), user.getFullName());
	}

	private static List<OrganisationHealthSnapshot.TeamSize> teamSizes(List<User> users, List<Team> teams) {
		Map<UUID, Long> memberCounts = users.stream()
				.filter(user -> user.getTeamId() != null)
				.collect(Collectors.groupingBy(User::getTeamId, Collectors.counting()));
		return teams.stream()
				.map(team -> new OrganisationHealthSnapshot.TeamSize(
						team.getId(),
						team.getName(),
						team.getColour(),
						memberCounts.getOrDefault(team.getId(), 0L)))
				.sorted(TEAM_SIZE_ORDER)
				.toList();
	}

	private static OrganisationHealthSnapshot.Structure structure(
			List<User> users,
			Map<UUID, List<User>> reportsByManagerId,
			Map<UUID, Integer> depths) {
		long managerCount = reportsByManagerId.size();
		long totalReports = reportsByManagerId.values().stream().mapToLong(List::size).sum();
		long maximumSpan = reportsByManagerId.values().stream().mapToLong(List::size).max().orElse(0);
		int maximumDepth = depths.values().stream().mapToInt(Integer::intValue).max().orElse(0);
		double averageDepth = users.isEmpty()
				? 0.0
				: depths.values().stream().mapToInt(Integer::intValue).average().orElse(0.0);
		return new OrganisationHealthSnapshot.Structure(
				managerCount,
				managerCount == 0 ? 0.0 : (double) totalReports / managerCount,
				maximumSpan,
				averageDepth,
				maximumDepth);
	}

	private static Map<UUID, Integer> reportingDepths(List<User> users, Map<UUID, User> usersById) {
		Map<UUID, Integer> depths = new HashMap<>();
		for (User user : users) {
			if (depths.containsKey(user.getId())) {
				continue;
			}
			List<User> path = new ArrayList<>();
			User current = user;
			while (current != null && !depths.containsKey(current.getId())) {
				path.add(current);
				current = current.getManagerId() == null ? null : usersById.get(current.getManagerId());
			}
			int depth = current == null ? -1 : depths.get(current.getId());
			for (int index = path.size() - 1; index >= 0; index--) {
				depths.put(path.get(index).getId(), ++depth);
			}
		}
		return depths;
	}

	private static Map<UUID, User> usersById(List<User> users) {
		Map<UUID, User> usersById = new LinkedHashMap<>();
		for (User user : users) {
			if (usersById.putIfAbsent(user.getId(), user) != null) {
				throw new InvalidOrgChartException("Duplicate user ID: " + user.getId());
			}
		}
		return usersById;
	}

	private static void validateReportingGraph(List<User> users, Map<UUID, User> usersById) {
		Map<UUID, VisitState> states = new HashMap<>();
		for (User start : users) {
			if (states.get(start.getId()) == VisitState.VALIDATED) {
				continue;
			}
			List<UUID> path = new ArrayList<>();
			User current = start;
			while (current != null) {
				VisitState state = states.get(current.getId());
				if (state == VisitState.VALIDATED) {
					break;
				}
				if (state == VisitState.VISITING) {
					throw new InvalidOrgChartException("Reporting cycle detected at user: " + current.getId());
				}
				states.put(current.getId(), VisitState.VISITING);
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
			path.forEach(userId -> states.put(userId, VisitState.VALIDATED));
		}
	}

	private static Map<UUID, List<User>> reportsByManagerId(List<User> users) {
		return users.stream()
				.filter(user -> user.getManagerId() != null)
				.collect(Collectors.groupingBy(
						User::getManagerId,
						LinkedHashMap::new,
						Collectors.toList()));
	}

	private enum VisitState {
		VISITING,
		VALIDATED
	}
}
