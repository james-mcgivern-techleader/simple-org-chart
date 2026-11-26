package com.jm.simpleorgchart.health;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.jm.simpleorgchart.jobrole.JobRole;
import com.jm.simpleorgchart.jobrole.JobRoleService;
import com.jm.simpleorgchart.orgchart.InvalidOrgChartException;
import com.jm.simpleorgchart.position.Position;
import com.jm.simpleorgchart.position.PositionRepository;
import com.jm.simpleorgchart.team.Team;
import com.jm.simpleorgchart.team.TeamService;
import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.user.UserService;

@Service
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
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
	private static final Comparator<OrganisationHealthSnapshot.PositionIndicator> POSITION_ORDER = Comparator
			.comparing(OrganisationHealthSnapshot.PositionIndicator::jobRoleName, String.CASE_INSENSITIVE_ORDER)
			.thenComparing(OrganisationHealthSnapshot.PositionIndicator::positionId);
	private static final Comparator<OrganisationHealthSnapshot.ManagerSpan> SPAN_ORDER = Comparator
			.comparingLong(OrganisationHealthSnapshot.ManagerSpan::directReportCount).reversed()
			.thenComparing(OrganisationHealthSnapshot.ManagerSpan::jobRoleName, String.CASE_INSENSITIVE_ORDER)
			.thenComparing(OrganisationHealthSnapshot.ManagerSpan::positionId);

	private final UserService userService;
	private final PositionRepository positionRepository;
	private final TeamService teamService;
	private final JobRoleService jobRoleService;

	public OrganisationHealthService(
			UserService userService,
			TeamService teamService,
			JobRoleService jobRoleService,
			PositionRepository positionRepository) {
		this.userService = userService;
		this.positionRepository = positionRepository;
		this.teamService = teamService;
		this.jobRoleService = jobRoleService;
	}

	public OrganisationHealthSnapshot calculate(boolean includeAttention) {
		// All bulk reads share one repeatable-read snapshot. Resolve structure from the explicit position snapshot.
		List<Position> positions = positionRepository.findAllByOrderByIdAsc();
		List<User> users = userService.list();
		List<Team> teams = teamService.list();
		Map<UUID, Position> positionsById = positionsById(positions);
		validateReportingGraph(positions, positionsById);
		Map<UUID, User> occupants = occupants(users, positionsById);
		Map<UUID, List<Position>> reports = reportsByManagerId(positions);
		Map<UUID, Integer> depths = reportingDepths(positions, positionsById);
		var sizes = teamSizes(users, teams, positionsById);
		long vacantCount = positions.size() - occupants.size();
		var overview = new OrganisationHealthSnapshot.Overview(
				positions.size(), occupants.size(), vacantCount, roundedRatio(vacantCount * 100, positions.size()),
				users.size(), users.stream().filter(User::isContractor).count(), teams.size(), sizes,
				structure(positions, reports, depths));
		return new OrganisationHealthSnapshot(overview,
				includeAttention ? attention(positions, users, sizes, reports, occupants) : null);
	}

	private OrganisationHealthSnapshot.Attention attention(
			List<Position> positions, List<User> users, List<OrganisationHealthSnapshot.TeamSize> sizes,
			Map<UUID, List<Position>> reports, Map<UUID, User> occupants) {
		List<JobRole> roles = jobRoleService.list();
		Map<UUID, JobRole> rolesById = roles.stream().collect(Collectors.toMap(JobRole::getId, Function.identity()));
		Function<Position, OrganisationHealthSnapshot.PositionIndicator> indicator = position -> {
			JobRole role = rolesById.get(position.getJobRole().getId());
			if (role == null) {
				throw new InvalidOrgChartException("Missing job role for position: " + position.getId());
			}
			User occupant = occupants.get(position.getId());
			return new OrganisationHealthSnapshot.PositionIndicator(position.getId(), role.getName(),
					occupant == null ? null : occupant.getFullName(), occupant == null);
		};
		var roots = positions.stream().filter(p -> p.getManagerPositionId() == null)
				.map(indicator).sorted(POSITION_ORDER).toList();
		var withoutTeams = positions.stream().filter(p -> p.getTeamId() == null)
				.map(indicator).sorted(POSITION_ORDER).toList();
		var incomplete = users.stream().filter(u -> !u.isProfileComplete())
				.map(OrganisationHealthService::person).sorted(PERSON_ORDER).toList();
		var onePersonTeams = sizes.stream().filter(t -> t.memberCount() == 1)
				.map(t -> new OrganisationHealthSnapshot.TeamIndicator(t.teamId(), t.teamName()))
				.sorted(TEAM_ORDER).toList();
		var similarRoles = JobRoleSimilarity.findMatches(roles).stream()
				.map(match -> new OrganisationHealthSnapshot.SimilarJobRoles(match.first().getId(),
						match.first().getName(), match.second().getId(), match.second().getName())).toList();
		var managers = positions.stream().filter(p -> reports.containsKey(p.getId())).map(p -> {
			var value = indicator.apply(p);
			return new OrganisationHealthSnapshot.ManagerSpan(value.positionId(), value.jobRoleName(),
					value.occupantFullName(), value.vacant(), reports.get(p.getId()).size());
		}).sorted(SPAN_ORDER).toList();
		return new OrganisationHealthSnapshot.Attention(Math.max(0, roots.size() - 1),
				roots.size() > 1 ? roots : List.of(), withoutTeams, incomplete, onePersonTeams, similarRoles,
				managers.stream().filter(m -> m.directReportCount() > WIDE_MANAGER_SPAN_THRESHOLD).toList(),
				managers.stream().filter(OrganisationHealthSnapshot.ManagerSpan::vacant).toList());
	}

	private static Map<UUID, User> occupants(List<User> users, Map<UUID, Position> positions) {
		Map<UUID, User> occupants = new HashMap<>();
		var ids = new HashSet<UUID>();
		for (User user : users) {
			if (!ids.add(user.getId())) {
				throw new InvalidOrgChartException("Duplicate user ID: " + user.getId());
			}
			if (user.getPositionId() == null) {
				continue;
			}
			if (!positions.containsKey(user.getPositionId())) {
				throw new InvalidOrgChartException("Missing occupied position: " + user.getPositionId());
			}
			if (occupants.putIfAbsent(user.getPositionId(), user) != null) {
				throw new InvalidOrgChartException("Duplicate occupant for position: " + user.getPositionId());
			}
		}
		return occupants;
	}

	/** Percent and averages round HALF_UP to one decimal. Empty denominators return zero.
	 * Span divides all reporting edges by positions with reports; depth includes every position, with roots at zero.
	 * Vacancy divides vacant positions by all positions; provisioned users are not positions.
	 */
	private static double roundedRatio(long numerator, long denominator) {
		return denominator == 0 ? 0 : BigDecimal.valueOf(numerator)
				.divide(BigDecimal.valueOf(denominator), 1, RoundingMode.HALF_UP).doubleValue();
	}

	private static OrganisationHealthSnapshot.Person person(User user) {
		return new OrganisationHealthSnapshot.Person(user.getId(), user.getFullName());
	}

	private static List<OrganisationHealthSnapshot.TeamSize> teamSizes(List<User> users, List<Team> teams, Map<UUID, Position> positions) {
		Map<UUID, Long> memberCounts = users.stream()
				.filter(user -> user.getPositionId() != null)
				.map(user -> positions.get(user.getPositionId()))
				.filter(position -> position.getTeamId() != null)
				.collect(Collectors.groupingBy(Position::getTeamId, Collectors.counting()));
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
			List<Position> positions,
			Map<UUID, List<Position>> reportsByManagerId,
			Map<UUID, Integer> depths) {
		long managerCount = reportsByManagerId.size();
		long totalReports = reportsByManagerId.values().stream().mapToLong(List::size).sum();
		long maximumSpan = reportsByManagerId.values().stream().mapToLong(List::size).max().orElse(0);
		int maximumDepth = depths.values().stream().mapToInt(Integer::intValue).max().orElse(0);
		double averageDepth = roundedRatio(depths.values().stream().mapToLong(Integer::longValue).sum(), positions.size());
		return new OrganisationHealthSnapshot.Structure(
				managerCount,
				roundedRatio(totalReports, managerCount),
				maximumSpan,
				averageDepth,
				maximumDepth);
	}

	private static Map<UUID, Integer> reportingDepths(List<Position> positions, Map<UUID, Position> positionsById) {
		Map<UUID, Integer> depths = new HashMap<>();
		for (Position position : positions) {
			if (depths.containsKey(position.getId())) {
				continue;
			}
			List<Position> path = new ArrayList<>();
			Position current = position;
			while (current != null && !depths.containsKey(current.getId())) {
				path.add(current);
				current = current.getManagerPositionId() == null ? null : positionsById.get(current.getManagerPositionId());
			}
			int depth = current == null ? -1 : depths.get(current.getId());
			for (int index = path.size() - 1; index >= 0; index--) {
				depths.put(path.get(index).getId(), ++depth);
			}
		}
		return depths;
	}

	private static Map<UUID, Position> positionsById(List<Position> positions) {
		Map<UUID, Position> positionsById = new LinkedHashMap<>();
		for (Position position : positions) {
			if (positionsById.putIfAbsent(position.getId(), position) != null) {
				throw new InvalidOrgChartException("Duplicate position ID: " + position.getId());
			}
		}
		return positionsById;
	}

	private static void validateReportingGraph(List<Position> positions, Map<UUID, Position> positionsById) {
		Map<UUID, VisitState> states = new HashMap<>();
		for (Position start : positions) {
			if (states.get(start.getId()) == VisitState.VALIDATED) {
				continue;
			}
			List<UUID> path = new ArrayList<>();
			Position current = start;
			while (current != null) {
				VisitState state = states.get(current.getId());
				if (state == VisitState.VALIDATED) {
					break;
				}
				if (state == VisitState.VISITING) {
					throw new InvalidOrgChartException("Reporting cycle detected at position: " + current.getId());
				}
				states.put(current.getId(), VisitState.VISITING);
				path.add(current.getId());
				UUID managerId = current.getManagerPositionId();
				if (managerId == null) {
					break;
				}
				current = positionsById.get(managerId);
				if (current == null) {
					throw new InvalidOrgChartException("Missing manager: " + managerId);
				}
			}
			path.forEach(positionId -> states.put(positionId, VisitState.VALIDATED));
		}
	}

	private static Map<UUID, List<Position>> reportsByManagerId(List<Position> positions) {
		return positions.stream()
				.filter(position -> position.getManagerPositionId() != null)
				.collect(Collectors.groupingBy(
						Position::getManagerPositionId,
						LinkedHashMap::new,
						Collectors.toList()));
	}

	private enum VisitState {
		VISITING,
		VALIDATED
	}
}
