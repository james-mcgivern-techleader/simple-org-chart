package com.jm.simpleorgchart.orgchart;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.jm.simpleorgchart.jobrole.JobRole;
import com.jm.simpleorgchart.jobrole.JobRoleService;
import com.jm.simpleorgchart.position.Position;
import com.jm.simpleorgchart.position.PositionNotFoundException;
import com.jm.simpleorgchart.position.PositionRepository;
import com.jm.simpleorgchart.team.Team;
import com.jm.simpleorgchart.team.TeamNotFoundException;
import com.jm.simpleorgchart.team.TeamService;
import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.user.UserNotFoundException;
import com.jm.simpleorgchart.user.UserRepository;
import com.jm.simpleorgchart.user.UserOnboardingState;

@Service
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class OrgChartService {
	private final OrgChartDisclosureRepository disclosure;
	private final PositionRepository positions;
	private final UserRepository users;
	private final TeamService teamService;
	private final JobRoleService jobRoleService;

	public OrgChartService(PositionRepository positions, UserRepository users, TeamService teamService,
			JobRoleService jobRoleService, OrgChartDisclosureRepository disclosure) {
		this.disclosure = disclosure;
		this.positions = positions;
		this.users = users;
		this.teamService = teamService;
		this.jobRoleService = jobRoleService;
	}

	public List<OrgChartNode> getOrgChart() {
		Graph graph = loadGraph();
		return forest(graph, graph.positions().values().stream().toList(), Integer.MAX_VALUE);
	}

	public List<OrgChartNode> getDefaultOrgChart() {
		Graph graph = loadGraph();
		return forest(graph, graph.positions().values().stream().toList(), 1);
	}

	public List<OrgChartNode> findReportsByPositionId(UUID positionId) {
		Graph graph = loadGraph();
		requirePosition(graph, positionId);
		List<UUID> reportIds = positions.findReportIdsByManagerPositionId(positionId);
		Set<UUID> expected = graph.reports().getOrDefault(positionId, List.of()).stream()
				.map(Position::getId).collect(Collectors.toSet());
		if (reportIds.size() != expected.size() || !new HashSet<>(reportIds).equals(expected)) {
			throw new InvalidOrgChartException("Inconsistent position reports");
		}
		return reportIds.stream().map(id -> buildNode(graph.positions().get(id), graph, graph.reports(), 0)).toList();
	}

	public OrgChartNode getFocusedOrgChart(UUID userId) {
		Graph graph = loadGraph();
		User user = graph.users().get(userId);
		if (user == null || user.getPositionId() == null || user.getOnboardingState() == UserOnboardingState.PROVISIONED) throw new UserNotFoundException(userId);
		return focusedPosition(graph, user.getPositionId());
	}

	public OrgChartNode getFocusedPositionOrgChart(UUID positionId) {
		return focusedPosition(loadGraph(), positionId);
	}

	public List<OrgChartNode> getFocusedTeamOrgChart(UUID teamId) {
		Graph graph = loadGraph();
		if (!graph.teams().containsKey(teamId)) throw new TeamNotFoundException(teamId);
		List<Position> members = graph.positions().values().stream()
				.filter(position -> teamId.equals(position.getTeamId())).toList();
		return forest(graph, members, Integer.MAX_VALUE);
	}

	private OrgChartNode focusedPosition(Graph graph, UUID positionId) {
		Position selected = requirePosition(graph, positionId);
		OrgChartNode subtree = buildNode(selected, graph, graph.reports(), Integer.MAX_VALUE);
		UUID managerId = selected.getManagerPositionId();
		while (managerId != null) {
			Position manager = graph.positions().get(managerId);
			subtree = enrich(manager, graph, graph.reports().getOrDefault(managerId, List.of()).size(), List.of(subtree));
			managerId = manager.getManagerPositionId();
		}
		return subtree;
	}

	private Position requirePosition(Graph graph, UUID id) {
		Position position = graph.positions().get(id);
		if (position == null) throw new PositionNotFoundException(id);
		return position;
	}

	private List<OrgChartNode> forest(Graph graph, List<Position> included, int depth) {
		Set<UUID> includedIds = included.stream().map(Position::getId).collect(Collectors.toSet());
		Map<UUID, List<Position>> reports = reportsByManager(included);
		return included.stream()
				.filter(position -> position.getManagerPositionId() == null || !includedIds.contains(position.getManagerPositionId()))
				.map(position -> buildNode(position, graph, reports, depth)).toList();
	}

	private OrgChartNode buildNode(Position position, Graph graph, Map<UUID, List<Position>> reports, int depth) {
		List<Position> children = reports.getOrDefault(position.getId(), List.of());
		List<OrgChartNode> loaded = depth == 0 ? List.of() : children.stream()
				.map(child -> buildNode(child, graph, reports, depth - 1)).toList();
		return enrich(position, graph, children.size(), loaded);
	}

	private OrgChartNode enrich(Position position, Graph graph, long count, List<OrgChartNode> reports) {
		User occupant = graph.occupants().get(position.getId());
		OrgChartDisclosureRepository.Fields fields = occupant == null ? null : graph.visible().get(occupant.getId());
		return new OrgChartNode(position.getId(), position.getManagerPositionId(), occupant,
				graph.teams().get(position.getTeamId()), graph.roles().get(position.getJobRole().getId()), count, reports,
				fields == null ? null : fields.email(), fields == null ? null : fields.supplierName());
	}

	// Structural facts and optional-field disclosure share the PostgreSQL repeatable-read snapshot.
	private Graph loadGraph() {
		Map<UUID, Position> positionIndex = index(positions.findAllByOrderByIdAsc(), Position::getId);
		Map<UUID, User> userIndex = index(users.findAllByOrderByIdAsc(), User::getId);
		Map<UUID, Team> teams = index(teamService.list(), Team::getId);
		Map<UUID, JobRole> roles = index(jobRoleService.list(), JobRole::getId);
		Map<UUID, User> occupants = new LinkedHashMap<>();
		for (User user : userIndex.values()) {
			UUID positionId = user.getPositionId();
			if (positionId == null || user.getOnboardingState() == UserOnboardingState.PROVISIONED) continue;
			if (!positionIndex.containsKey(positionId)) throw new InvalidOrgChartException("Missing occupied position");
			if (occupants.putIfAbsent(positionId, user) != null) throw new InvalidOrgChartException("Duplicate position occupant");
		}
		for (Position position : positionIndex.values()) {
			if (position.getJobRole() == null || !roles.containsKey(position.getJobRole().getId())) {
				throw new InvalidOrgChartException("Missing position job role");
			}
			if (position.getTeamId() != null && !teams.containsKey(position.getTeamId())) {
				throw new InvalidOrgChartException("Missing position team");
			}
		}
		validateReportingGraph(positionIndex);
		return new Graph(positionIndex, userIndex, occupants, teams, roles, reportsByManager(positionIndex.values().stream().toList()), disclosure.visibleFields());
	}

	private <T> Map<UUID, T> index(List<T> values, Function<T, UUID> id) {
		Map<UUID, T> result = new LinkedHashMap<>();
		for (T value : values) {
			if (result.putIfAbsent(id.apply(value), value) != null) throw new InvalidOrgChartException("Duplicate chart reference");
		}
		return result;
	}

	private Map<UUID, List<Position>> reportsByManager(List<Position> positions) {
		return positions.stream().filter(position -> position.getManagerPositionId() != null)
				.collect(Collectors.groupingBy(Position::getManagerPositionId, LinkedHashMap::new, Collectors.toList()));
	}

	private void validateReportingGraph(Map<UUID, Position> positions) {
		Set<UUID> validated = new HashSet<>();
		for (Position start : positions.values()) {
			Set<UUID> path = new HashSet<>();
			Position current = start;
			while (current != null && !validated.contains(current.getId())) {
				if (!path.add(current.getId())) throw new InvalidOrgChartException("Position reporting cycle");
				UUID managerId = current.getManagerPositionId();
				current = managerId == null ? null : positions.get(managerId);
				if (managerId != null && current == null) throw new InvalidOrgChartException("Missing manager position");
			}
			validated.addAll(path);
		}
	}

	private record Graph(Map<UUID, Position> positions, Map<UUID, User> users, Map<UUID, User> occupants,
			Map<UUID, Team> teams, Map<UUID, JobRole> roles, Map<UUID, List<Position>> reports, Map<UUID, OrgChartDisclosureRepository.Fields> visible) {}
}
